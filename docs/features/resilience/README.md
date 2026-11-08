# Resilience — Feature Documentation

## Overview & Requirements

Resilience protects AI and external calls from transient failures (timeouts, connection resets,
HTTP 429/5xx) by wrapping them in Reactor-native timeouts and bounded retries with backoff, and by
mapping exhausted/failed calls to a stable domain exception. It deliberately retries **only**
transient failures and never masks permanent errors.

Requirements satisfied (project specification):

- §34 Resilience — timeouts, bounded retries with exponential backoff, retry only for transient
  failures, and handling of `HTTP 429`, `HTTP 5xx`, timeouts and connection errors.

## Implementation Details

| Class | Responsibility |
|-------|----------------|
| `src/main/java/com/nexusai/platform/resilience/AiResilienceService.java` | Provides `wrapLlmCall(...)`, `wrapOnce(...)`, `wrapStream(...)` and `wrapExternalCall(...)` operators (timeout + retry + error mapping). |

### How it wraps AI calls

There is **no REST API** for this feature. Instead, `AiResilienceService` exposes four generic methods,
each guarding a reactive source with a timeout and mapping non-domain errors to
`SwExternalServiceException`:

```java
// Timeout + bounded retries of transient failures. For idempotent calls (chat, structured output, RAG).
public <T> Mono<T> wrapLlmCall(String operation, Supplier<Mono<T>> supplier);
public <T> Mono<T> wrapLlmCall(String operation, Supplier<Mono<T>> supplier, long timeoutMs);

// Timeout only, NO retry. For calls with side effects (tool-augmented chat) where a retry could
// re-trigger tools / duplicate side effects.
public <T> Mono<T> wrapOnce(String operation, Supplier<Mono<T>> supplier, long timeoutMs);

// Idle-timeout only, NO retry. For streaming responses: partial output may already have been sent.
public <T> Flux<T> wrapStream(String operation, Supplier<Flux<T>> supplier, long timeoutMs);

// Timeout (floor 1000ms) + bounded retries. For generic external HTTP/IO calls.
public <T> Mono<T> wrapExternalCall(String operation, Supplier<Mono<T>> supplier, long timeoutMs);
```

`wrapLlmCall`, `wrapLlmCall(...timeoutMs)` and `wrapExternalCall` delegate to the private
`wrapMono(...)` operator chain (timeout + `retryWhen`). `wrapOnce` and `wrapStream` deliberately
skip retries.

A call site wraps its reactive AI/HTTP operation like:

```java
return resilience.wrapLlmCall("chat.completion",
        () -> Mono.fromCallable(() -> chatClientBuilder.build().prompt()... .call().content())
                  .subscribeOn(Schedulers.boundedElastic()));
```

The operator chain applied by `wrapMono(...)` (used by `wrapLlmCall`/`wrapExternalCall`):

```mermaid
flowchart LR
    S[Mono.defer supplier] --> T[timeout<br/>LLM 30s / external >= 1s]
    T --> R[retryWhen<br/>Retry.backoff, max 2 retries, 120ms base]
    R --> F{transient?}
    F -->|yes| R
    F -->|no| E[propagate]
    R -->|exhausted| X[SwExternalServiceException]
    T --> M[onErrorMap<br/>non-domain -> SwExternalServiceException]
    E --> M
```

`wrapOnce(...)` and `wrapStream(...)` use a shorter chain — `defer` → `timeout` → `onErrorMap` —
with **no** `retryWhen` step, for the reasons noted above.

### Constants and behaviour

| Aspect | Value |
|--------|-------|
| Max retries | `MAX_RETRIES = 2` (`wrapLlmCall`, `wrapExternalCall` only) |
| Default LLM timeout | `DEFAULT_TIMEOUT_MS = 30_000L` (used when no positive timeout is passed) |
| External timeout floor | `Math.max(1000L, timeoutMs)` |
| Backoff base | `Duration.ofMillis(120)` via `Retry.backoff(...)` |
| Exhausted retries | Converted to `SwExternalServiceException` ("failed after retries") |
| Other errors | Non-domain errors mapped to `SwExternalServiceException` |
| `wrapOnce` / `wrapStream` | Timeout + error mapping only, never retried |

Transient detection (`isTransient`) matches a `TimeoutException`, a class name containing
`timeout`, or a message/cause containing any of: `timeout`, `timed out`, `connection reset`,
`connection refused`, `502`, `503`, `504`, `429`, `too many requests`, `rate limit`,
`temporarily unavailable`, `server error`, `unavailable`, `reset by peer`, `broken pipe`.

Any error that is already a `SwBpmJsonApiException` is left untouched (not re-wrapped).

## API Specification

This feature has no REST endpoint. It is a cross-cutting operator used to wrap AI/provider calls. To
mirror the behaviour when documenting other features: a wrapped call that ultimately fails surfaces
as `SwExternalServiceException` (default HTTP `502`) rendered by
`src/main/java/com/nexusai/platform/exception/GlobalExceptionHandler.java` as:

```json
{
  "timestamp": null,
  "status": 502,
  "code": "EXTERNAL_SERVICE_FAILURE",
  "message": "chat.completion failed after retries: ...",
  "path": "/api/v1/..."
}
```

> **Current wiring status:** `AiResilienceService` is a `@Component` and is now injected by every
> model-calling service:
>
> | Call site | Method used | Operation |
> |-----------|-------------|-----------|
> | `chat/ChatServiceImpl` | `wrapLlmCall` | `chat.completion` |
> | `chat/ChatServiceImpl` | `wrapStream` | `chat.stream` |
> | `structured/StructuredAiServiceImpl` | `wrapLlmCall` | `structured.extract` / `structured.summarize` / `structured.classify` |
> | `tools/ToolAiServiceImpl` | `wrapOnce` | `tools.chat` |
> | `rag/InMemoryRagService` | `wrapLlmCall` | `rag.query` |
> | `rag/advanced/AdvancedRagService` | `wrapLlmCall` | `rag.advanced.synthesize` |
>
> Note the deliberate split: idempotent generation and RAG calls retry; tool-augmented chat uses
> `wrapOnce` (a retry could re-run the tools) and streaming uses `wrapStream` (partial output may
> already be delivered). Other services (multimodal, AI SQL) still guard model calls with their own
> try/catch fallbacks.

## Configuration

`AiResilienceService` itself has no externalized configuration — its retry count and backoff are
compile-time constants summarized above. Callers may pass a per-operation timeout, and the chat
service sources its streaming and completion timeouts from the AI configuration:

```yaml
ai:
  chat:
    timeout-ms: 30000   # ChatServiceImpl.aiTimeoutMs(); 0/blank falls back to DEFAULT_TIMEOUT_MS
```

If per-operation timeouts are needed elsewhere later, `wrapExternalCall(operation, supplier, timeoutMs)`
already accepts a caller-supplied timeout.

## Dependencies

From `build.gradle`:

| Dependency | Why |
|------------|-----|
| `org.springframework.boot:spring-boot-starter-webflux` | Pulls in Reactor (`reactor-core`, `reactor.util.retry.Retry`) used for timeout/backoff. |
| `io.github.resilience4j:resilience4j-spring-boot3:2.2.0` | **Commented out.** A Boot 4-compatible release of Resilience4j is not yet available; the code uses Reactor retry instead. |

The `build.gradle` comment states:

```
// --- TODO(Phase 2+): resilience4j-spring-boot4 not yet available; upgrade when a Boot 4-compatible release exists. ---
// implementation 'io.github.resilience4j:resilience4j-spring-boot3:2.2.0'
```

## Usage

Wrapping a reactive call at a new call site:

```java
@Service
public class MyAiService {
    private final AiResilienceService resilience;
    // constructor injection ...

    public Mono<String> ask(String prompt) {
        return resilience.wrapLlmCall("my-op",
                () -> Mono.fromCallable(() -> chatClient.prompt().user(prompt).call().content())
                          .subscribeOn(Schedulers.boundedElastic()));
    }

    public Mono<String> fetch(String url) {
        return resilience.wrapExternalCall("http.fetch",
                () -> webClient.get().uri(url).retrieve().bodyToMono(String.class),
                5_000L);
    }
}
```

Because the retry filter only matches transient signals, a permanent failure (e.g. a 400 from the
provider) is not retried and propagates (wrapped as `SwExternalServiceException`).

## Testing

`src/test/java/com/nexusai/platform/resilience/AiResilienceServiceTest.java` covers the operators with
`reactor-test`'s `StepVerifier`:

| Test | Asserts |
|------|---------|
| `wrapLlmCallPassesThroughSuccess` | A successful result is forwarded unchanged. |
| `wrapLlmCallRetriesTransientFailureThenSucceeds` | A transient failure is retried (attempt count = 3) and then succeeds. |
| `wrapLlmCallDoesNotRetryDomainError` | An `SwValidationException` propagates untouched and is attempted once. |
| `wrapLlmCallMapsUnexpectedError` | A non-domain error becomes `SwExternalServiceException`. |
| `wrapLlmCallTimesOutSlowCall` | A `Mono.never()` call times out and surfaces as `SwExternalServiceException`. |
| `wrapOnceDoesNotRetry` | The single-attempt path is attempted exactly once. |
| `wrapStreamForwardsChunks` | All streamed chunks are delivered and the stream completes. |
| `wrapStreamMapsFailure` | A stream error becomes `SwExternalServiceException` and is not retried. |
| `wrapExternalCallMapsFailure` | A non-transient external error becomes `SwExternalServiceException`. |

Run them with:

```bash
./gradlew test --tests "com.nexusai.platform.resilience.AiResilienceServiceTest"
```

## Related

- Learning doc: `[docs/learning/14-production.md](../../learning/14-production.md)`
- Rate limiting (companion cross-cutting concern): `[docs/features/rate-limiting/README.md](../rate-limiting/README.md)`
- Multimodal AI (has its own graceful fallback): `[docs/features/multimodal/README.md](../multimodal/README.md)`
