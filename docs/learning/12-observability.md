# Observability

**Observability** is the ability to understand a running system from its outputs: metrics, traces and
logs. For AI workloads this matters because latency and cost are dominated by external model calls and
retrieval. This guide covers Actuator, Micrometer metrics, Micrometer Tracing, and the correlation ID in
the Nexus AI Platform.

> Feature reference: [`docs/features/observability/README.md`](../features/observability/README.md)

## Concepts

- **Actuator** — Spring Boot's operational endpoints (`/actuator/health`, `/actuator/metrics`, ...).
- **Micrometer** — the metrics facade; `MeterRegistry` holds counters, timers and gauges.
- **Micrometer Tracing** — distributed tracing with a bridge (here, Brave) and b3/W3C propagation.
- **Correlation ID** — a per-request identifier propagated through logs, metrics and traces.
- **MDC** — SLF4J's thread-local diagnostic context; the place the correlation ID is kept for logging.

## How it works in this codebase

**Correlation ID.** `common/CorrelationIdWebFilter` (a `WebFilter` ordered at `-100`) reads the
`X-Correlation-Id` request header, generates a UUID when missing or blank, echoes it on the response,
and stores it in the MDC under the key `correlationId`:

```java
return chain.filter(exchange)
        .doFirst(() -> MDC.put(MDC_KEY, finalCorrelationId))
        .doFinally(signal -> MDC.remove(MDC_KEY));
```

Because Reactor pipelines hop threads, `config/TracingConfig` registers a `Schedulers.onScheduleHook`
that snapshots the MDC and restores it around each scheduled task (and, when available, installs a
Reactor `ContextSnapshot` thread-local accessor for `slf4j-mdc`).

**Metrics.** `observability/AiMetricsService` is the reporting helper:

```java
public void increment(String name, String... tags)
public <T> T timed(String name, Supplier<T> block, String... tags)
public void recordDuration(String name, Duration duration, String... tags)
```

It caches `Counter`/`Timer` instances in `ConcurrentHashMap`s keyed by name + tags so meters are created
once. Metric names are centralised in `observability/ObservationConstants` (e.g. `ai.chat.requests`,
`ai.rag.retrieval.latency`, `ai.embedding.latency`, `ai.tool.calls`, `ai.ratelimit.exceeded`).
`observability/ObservationConfig` contributes a `MeterFilter` that accepts only meters whose name starts
with `ai.`, `mcp.`, `rag.` or `rate_limit.`. Today `RateLimitWebFilter` records `ai.ratelimit.total` and
`ai.ratelimit.exceeded`; other constants are declared for the chat/RAG/embedding/tool/MCP paths.

**Health.** `admin/HealthCheckEndpointExtension` is a `HealthIndicator` registered as component
`aiSqlDemo`; it opens a read-only connection to the in-memory H2 AI SQL database and reports `UP`/`DOWN`.

**Logging.** The console and file patterns include the correlation ID plus trace/span IDs:

```text
... %logger{36} [%X{correlationId:-no-cid}] [%X{traceId:-} %X{spanId:-}] - %msg%n
```

```mermaid
flowchart LR
    REQ[Request] --> CID[CorrelationIdWebFilter]
    CID --> MDC[(MDC: correlationId)]
    CID --> H[Controller / Service]
    H --> AM[AiMetricsService / MeterRegistry]
    AM --> ACT[/actuator/metrics, /actuator/prometheus/]
    MDC --> LOG[Logs: %X{correlationId}]
    H --> TR[Micrometer Tracing: traceId/spanId]
```

## Example

```bash
# Health with components
curl -s http://localhost:8080/actuator/health

# A specific AI meter name, then a tagged scrape
curl -s http://localhost:8080/actuator/metrics | grep '"name" : "ai.'
curl -s http://localhost:8080/actuator/metrics/ai.ratelimit.exceeded

# Correlation ID is echoed and appears in logs
curl -si -H "X-Correlation-Id: demo-123" http://localhost:8080/actuator/health | grep -i x-correlation-id
```

Recording a metric from application code:

```java
aiMetricsService.increment(ObservationConstants.AI_CHAT_REQUESTS, "model", "gemini");
String answer = aiMetricsService.timed(ObservationConstants.AI_CHAT_LATENCY, () -> callModel(prompt), "op", "chat");
```

## Common pitfalls

- **MDC is thread-local**: without the `TracingConfig` schedule hook, the correlation ID silently
  disappears when work moves to a Reactor scheduler thread.
- **Avoid a `MeterRegistry`/`MeterFilter` bean cycle**: `ObservationConfig` deliberately does not inject
  the registry; common tags come from `management.metrics.tags.*` in YAML.
- **Do not log sensitive payloads**: the platform logs correlation IDs and structured fields, never
  full prompts/responses by default.
- **Only whitelisted metric prefixes are exported**: meters not named `ai.*`, `mcp.*`, `rag.*` or
  `rate_limit.*` are filtered out by `ObservationConfig`.
- **Health detail visibility varies by profile**: details are `when_authorized` in the default profile,
  `always` in `local`, and `never` in `docker`.

## Related

- Feature documentation: [`docs/features/observability/README.md`](../features/observability/README.md)
- Security learning: [`docs/learning/13-security.md`](13-security.md)
- Production learning: [`docs/learning/14-production.md`](14-production.md)
