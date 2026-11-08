# Production Hardening

Moving an AI demo toward production means treating the model as an untrusted, slow, rate-limited,
occasionally-failing dependency — and constraining everything around it. This project demonstrates
four production concerns: **safe AI SQL**, **rate limiting**, **resilience**, and general
**hardening** (observability, bounded state, statelessness, secrets).

Feature docs:

- AI SQL: `[docs/features/ai-sql/README.md](../../features/ai-sql/README.md)`
- Rate limiting: `[docs/features/rate-limiting/README.md](../../features/rate-limiting/README.md)`
- Resilience: `[docs/features/resilience/README.md](../../features/resilience/README.md)`

## 1. AI SQL — never trust generated SQL

Letting an LLM write SQL against a real database is one of the highest-risk AI features. The
platform makes it demonstrably safe with **defense in depth** (see
`src/main/java/com/nexusai/platform/sql/`):

| Layer | Control |
|-------|---------|
| Generation | Prompt is forced SELECT-only; a deterministic fallback query is used if generation fails. |
| Validation (`AiSqlValidator`) | Reject writes/DDL keywords; require a read-only leading keyword; ban multiple statements, comments, and sleep/delay functions; enforce a table allowlist; append/cap `LIMIT`. |
| Execution (`AiSqlExecutor` + `DemoSqlDatabase`) | Isolated in-memory H2 in PostgreSQL mode, `readOnly(true)` connection, `setQueryTimeout(5)`, `setMaxRows(maxRows)`. |
| Answering | A natural-language summary is assembled from the result preview (no second LLM call). |

The pipeline is **NL → LLM → SQL → validation → read-only execution → result → answer**:

```mermaid
flowchart LR
    Q[Question] --> G[LLM generates SQL]
    G --> V{Validator}
    V -->|reject| R[400 VALIDATION_ERROR]
    V -->|accept| E[Read-only H2 execution]
    E --> A[Natural-language answer]
```

Key lesson: validation lives **between** the model and the database, and the database itself is a
sandbox — so even a malicious or malformed query cannot touch real data.

## 2. Rate limiting — protect the token budget

Expensive AI endpoints are throttled per identity per capability bucket by
`src/main/java/com/nexusai/platform/rate_limit/RateLimitWebFilter.java` and `RateLimitService`. The
filter maps path prefixes to buckets (`CHAT`, `RAG`, `EMBEDDINGS`, `MULTIMODAL`, `SQL`, `TOOLS`,
`MCP`), counts requests per minute in an in-process sliding window, and returns `429` with
`Retry-After: 60` when the limit is exceeded. Identity is taken from the `Authorization` header
(hashed), then `X-Forwarded-For`, then the remote address.

- Limits are configurable per bucket via `rate-limit.*` (`src/main/java/com/nexusai/platform/config/RateLimitProperties.java`); only `CHAT`, `RAG` and `EMBEDDINGS` have dedicated properties, the rest use the default.
- Buckets without a dedicated limit (multimodal, SQL, tools, MCP) use `rate-limit.defaults-requests-per-minute`.
- Rejections increment `ai.ratelimit.exceeded`; successes increment `ai.ratelimit.total`.

Key lesson: rate limiting belongs at the edge (a `WebFilter`), keyed by caller identity, so it
protects every downstream AI path uniformly. The current limiter is in-process; a distributed Redis
limiter is a documented future enhancement for horizontal scaling.

## 3. Resilience — retry only what is safe

`src/main/java/com/nexusai/platform/resilience/AiResilienceService.java` provides two Reactor operators,
`wrapLlmCall(...)` and `wrapExternalCall(...)`, that combine a timeout, bounded exponential backoff,
and error mapping:

- LLM calls: 30 s timeout, max 2 retries, 120 ms base backoff.
- External calls: caller-supplied timeout (floor 1 s), max 2 retries.
- Only **transient** failures are retried — timeouts, connection resets/refusals, `HTTP 429`,
  `HTTP 5xx`, `rate limit`, `unavailable`, `broken pipe`, etc.
- Exhausted retries and other errors become `SwExternalServiceException` (HTTP `502`); existing
  domain exceptions are left untouched.

Key lesson: **do not blindly retry.** A `400` from a provider is permanent and must not be retried;
a `429`/`503`/timeout is transient and may be. Note the wrapper is currently available but not yet
injected by the AI services — they use local try/catch fallbacks today.

## 4. Production hardening checklist

Beyond the three features above, the platform already applies:

- **Stateless REST + shared state in Redis** (conversations, vectors, cache) so instances scale
  horizontally.
- **Bounded state**: conversation history has `max-messages` + TTL; RAG context and tool results are
  bounded.
- **Observability**: Actuator + Micrometer metrics (`ai.*` names in
  `src/main/java/com/nexusai/platform/observability/ObservationConstants.java`), tracing, and a
  correlation ID propagated via the `X-Correlation-Id` header into the SLF4J MDC.
- **Consistent error handling**: `GlobalExceptionHandler` renders `ApiError` with a stable
  `ErrorCode`, never leaking stack traces.
- **Security**: JWT (OAuth2 resource server); `/api/v1/admin/**` requires `ADMIN`; secrets come only
  from environment variables (never logged, never hardcoded).
- **Validation**: Jakarta Bean Validation on request DTOs plus service-layer preconditions.

## Common pitfalls

- **Never skip SQL validation** because "the model usually behaves". Always validate between the
  model and the database, and keep the database sandboxed and read-only.
- **Don't retry non-idempotent or non-transient failures.** Retry storms on a degraded provider make
  outages worse.
- **A per-request rate limit without identity-keying is useless** (one caller starves everyone).
- **In-process rate limiting does not survive horizontal scaling** — plan for a shared store.
- **Mask sensitive data in logs** (the rate limiter hashes the `Authorization` value for identity
  precisely so raw tokens are never stored).

## Related

- AI SQL: `[docs/features/ai-sql/README.md](../../features/ai-sql/README.md)`
- Rate limiting: `[docs/features/rate-limiting/README.md](../../features/rate-limiting/README.md)`
- Resilience: `[docs/features/resilience/README.md](../../features/resilience/README.md)`
- Observability: `docs/learning/12-observability.md`
- Security: `docs/learning/13-security.md`
