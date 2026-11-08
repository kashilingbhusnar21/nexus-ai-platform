# Rate Limiting — Feature Documentation

## Overview & Requirements

Rate limiting protects the expensive AI endpoints from abuse and runaway token spend by capping how
many requests a given identity may make per minute, per capability "bucket". Limits are configurable
and the current implementation is an in-process sliding-window counter (Redis-backed distributed rate
limiting is a documented future enhancement, per the specification).

Requirements satisfied (project specification):

- §35 Rate Limiting — protect `/chat`, `/chat/stream`, `/rag/query`, `/embeddings`,
  `/image-analyze` (and the other AI surfaces) with configurable limits.

## Implementation Details

| Class | Responsibility |
|-------|----------------|
| `src/main/java/com/nexusai/platform/rate_limit/RateLimitWebFilter.java` | `WebFilter` that maps request paths to buckets, enforces the limit, emits metrics and returns `429` on rejection. |
| `src/main/java/com/nexusai/platform/rate_limit/RateLimitService.java` | In-memory sliding-window counter keyed by `bucket|identity`; declares the `Bucket` enum and the `RateLimitExceededException`. |
| `src/main/java/com/nexusai/platform/config/RateLimitProperties.java` | Typed binding for `rate-limit.*` (`@ConfigurationProperties(prefix = "rate-limit")`). |

### Path → bucket mapping

`RateLimitWebFilter.PATH_BUCKETS` matches the **longest** path prefix (an exact path or a
`path/key/...` descendant). The buckets are `CHAT`, `RAG`, `EMBEDDINGS`, `MULTIMODAL`, `SQL`,
`TOOLS`, `MCP`.

| Path prefix | Bucket |
|-------------|--------|
| `/api/v1/chat` | `CHAT` |
| `/api/v1/chat/stream` | `CHAT` |
| `/api/v1/chat/conversation` | `CHAT` |
| `/api/v1/rag` | `RAG` |
| `/api/v1/embeddings` | `EMBEDDINGS` |
| `/api/v1/ai/image-analyze` | `MULTIMODAL` |
| `/api/v1/ai/sql` | `SQL` |
| `/api/v1/ai` | `TOOLS` |
| `/api/v1/tools` | `TOOLS` |
| `/api/v1/mcp` | `MCP` |

Notes on the mapping:

- The structured-AI endpoints (`/api/v1/ai/extract`, `/summarize`, `/classify`) and the tool-chat
  endpoint under `/api/v1/ai/...` fall under the `TOOLS` bucket via the `/api/v1/ai` entry, unless a
  more specific (longer) prefix matches first.
- `GET`/`DELETE /api/v1/chat/conversations/{id}` also falls under the `CHAT` bucket (it matches the
  `/api/v1/chat` prefix).
- Only `CHAT`, `RAG` and `EMBEDDINGS` have dedicated limit properties; the remaining buckets use the
  default limit.
- Paths not in the map (e.g. `/actuator/**`, `/swagger-ui/**`) are not rate limited.

### Enforcement flow

```mermaid
sequenceDiagram
    participant Client
    participant F as RateLimitWebFilter
    participant S as RateLimitService
    participant M as MeterRegistry
    Client->>F: request
    F->>F: matchBucket(path) -> bucket?
    alt no bucket
        F->>F: chain.filter(exchange)
    else bucket matched
        F->>S: acquire(bucket, identity)
        alt under limit
            S-->>F: ok
            F->>M: counter(ai.ratelimit.total, bucket).increment()
            F->>F: chain.filter(exchange)
        else over limit
            S-->>F: throw RateLimitExceededException
            F->>M: counter(ai.ratelimit.exceeded, bucket).increment()
            F-->>Client: 429 Too Many Requests + Retry-After: 60
        end
    end
```

Key behaviours:

- `RateLimitWebFilter` is `@Order(Ordered.HIGHEST_PRECEDENCE + 10)`.
- `RateLimitService.acquire(bucket, identity)` uses a per-key `WindowState` holding a map of minute →
  count; it evicts minutes older than the previous minute, so it is effectively a rolling
  two-minute window counter. A limit `<= 0` is treated as unlimited (`Integer.MAX_VALUE`).
- The **identity** is derived in order: a non-blank `Authorization` header (hashed to `u-<hash>`, so
  raw tokens are never stored), else the first `X-Forwarded-For` value, else the remote address,
  else `"anon"`.
- On rejection the response is `429` with header `Retry-After: 60`; the filter records
  `ai.ratelimit.exceeded` (bucket-tagged) and returns without proceeding. Successful acquisitions
  increment `ai.ratelimit.total` (bucket-tagged).
- Rejection does **not** go through `GlobalExceptionHandler` — the filter writes the status directly.

## API Specification

Rate limiting is cross-cutting and has no dedicated REST endpoint. It applies to the following
existing endpoints:

| Method | Path | Bucket | Auth |
|--------|------|--------|------|
| POST | `/api/v1/chat` | `CHAT` | Authenticated |
| POST | `/api/v1/chat/stream` | `CHAT` | Authenticated |
| POST | `/api/v1/chat/conversation` | `CHAT` | Authenticated |
| GET | `/api/v1/chat/conversations/{id}` | `CHAT` | Authenticated |
| DELETE | `/api/v1/chat/conversations/{id}` | `CHAT` | Authenticated |
| POST | `/api/v1/rag/**` | `RAG` | Authenticated |
| POST | `/api/v1/embeddings` | `EMBEDDINGS` | Authenticated |
| POST | `/api/v1/ai/image-analyze` | `MULTIMODAL` | Authenticated |
| POST | `/api/v1/ai/sql` | `SQL` | Authenticated |
| POST | `/api/v1/ai/**` (extract/summarize/classify) | `TOOLS` | Authenticated |
| POST | `/api/v1/tools/**` | `TOOLS` | Authenticated |
| GET/POST | `/api/v1/mcp/**` | `MCP` | Authenticated |

Rejection response:

```http
HTTP/1.1 429 Too Many Requests
Retry-After: 60
```

The body is empty (the filter completes the exchange directly). This is distinct from the
`RATE_LIMITED` `ApiError` produced by `RateLimitExceededException` if the exception is raised inside
a handler path (the filter normally intercepts first).

## Configuration

Bound by `RateLimitProperties` (`@ConfigurationProperties(prefix = "rate-limit")`). Values are
defined in `src/main/resources/application.yml` (with local/test overrides).

| Property | Env var | Default (`application.yml`) | Description |
|----------|---------|-----------------------------|-------------|
| `rate-limit.defaults-requests-per-minute` | `RATE_LIMIT_DEFAULTS` | `60` | Limit applied to buckets without a dedicated property (`MULTIMODAL`, `SQL`, `TOOLS`, `MCP`). |
| `rate-limit.chat.requests-per-minute` | `RATE_LIMIT_CHAT` | `60` | `CHAT` bucket limit. |
| `rate-limit.rag.requests-per-minute` | `RATE_LIMIT_RAG` | `30` | `RAG` bucket limit. |
| `rate-limit.embeddings.requests-per-minute` | `RATE_LIMIT_EMBEDDINGS` | `100` | `EMBEDDINGS` bucket limit. |

`RateLimitService` also has an internal code fallback of `120` requests/minute when
`defaults-requests-per-minute` is entirely absent — but `application.yml` always supplies a value,
so the effective default is `60`.

Profile overrides:

| Profile | defaults | chat | rag | embeddings |
|---------|----------|------|-----|------------|
| `local` (`application-local.yml`) | 240 | 120 | 60 | 200 |
| `test` (`application-test.yml`) | 9999 | 9999 | 9999 | 9999 |

The `test` profile raises all limits to effectively disable throttling during tests.

## Dependencies

From `build.gradle`:

| Dependency | Why |
|------------|-----|
| `org.springframework.boot:spring-boot-starter-webflux` | Supplies the reactive `WebFilter` chain. |
| `org.springframework.boot:spring-boot-starter-actuator` | Provides the `MeterRegistry` used for the rate-limit counters. |

No dedicated rate-limiting library is used; the limiter is implemented in-process. Redis-backed
distributed rate limiting is listed as a future enhancement and is not wired in the current code.

## Usage

The limiter is transparent — no client change is needed. A client that exceeds its limit receives:

```bash
for i in $(seq 1 70); do
  curl -s -o /dev/null -w "%{http_code}\n" -X POST http://localhost:8080/api/v1/chat \
    -H "Content-Type: application/json" -H "Authorization: Bearer $TOKEN" \
    -d '{"message":"hi"}'
done
# the first N requests return 200; once the per-minute limit is reached the response is 429
```

To raise limits for local experimentation, override the env vars, e.g.
`RATE_LIMIT_CHAT=500 RATE_LIMIT_DEFAULTS=500`.

## Testing

| Test class | Coverage |
|------------|----------|
| `src/test/java/com/nexusai/platform/rate_limit/RateLimitServiceTest.java` | Acquiring up to the limit succeeds and the next acquire throws `RateLimitExceededException`; different identities have independent windows; different buckets have independent windows for the same identity. |

## Related

- Learning doc: `[docs/learning/14-production.md](../../learning/14-production.md)`
- Observability (metrics names): `[docs/features/mcp/README.md](../mcp/README.md)` and `docs/learning/12-observability.md`
- Decision record: `docs/adr/ADR-009-AI-observability-strategy.md`
