# Observability — Feature Documentation

## Overview & Requirements

The observability feature provides the operational surface for AI workloads: Actuator health and
metrics endpoints, Micrometer metric registries and AI metric name constants, Micrometer Tracing
(Brave bridge), and a correlation ID that ties a request through logs, metrics and traces.

PROJECT_SPEC §37 ("Observability") and §38 ("AI Request Logging") require Actuator, Micrometer,
Micrometer Tracing, AI metrics, a correlation ID per request, and structured AI logging that avoids
logging full prompts/responses by default.

This feature exposes **no REST API**; it is consumed through the Spring Boot Actuator management
endpoints and the log/trace pipeline.

## Implementation Details

| Class | Responsibility |
|-------|----------------|
| `common/CorrelationIdWebFilter` | `WebFilter` (order `-100`): reads or generates `X-Correlation-Id`, echoes it on the response, and puts it in the SLF4J MDC under key `correlationId`. |
| `config/TracingConfig` | Registers a Reactor `Schedulers.onScheduleHook` to propagate the MDC across scheduling boundaries, and (when available) installs a Reactor `ContextSnapshot` thread-local accessor for `slf4j-mdc`. |
| `observability/AiMetricsService` | Thin helper over `MeterRegistry` with cached counters/timers: `increment`, `timed`, `recordDuration`. |
| `observability/ObservationConstants` | Canonical metric name constants (`ai.*`, `ai.rag.*`, `ai.embedding.*`, `ai.tool.*`, `ai.mcp.*`, `ai.multimodal.*`, `ai.sql.*`, `ai.ratelimit.*`) and the correlation header name. |
| `observability/ObservationConfig` | Declares a `MeterFilter` that accepts meters whose name starts with `ai.`, `mcp.`, `rag.` or `rate_limit.`. |
| `admin/HealthCheckEndpointExtension` | `HealthIndicator` (component `aiSqlDemo`) verifying the AI SQL demo datasource is reachable and read-only. |
| `exception/GlobalExceptionHandler` | Logs unhandled exceptions at ERROR with the correlation ID. |

Correlation flow:

```mermaid
sequenceDiagram
    participant Client
    participant Filter as CorrelationIdWebFilter
    participant MDC as SLF4J MDC
    participant Handler as Controller/Service
    Client->>Filter: Request (X-Correlation-Id optional)
    Filter->>Filter: reuse or generate UUID
    Filter->>MDC: correlationId := <id>
    Filter->>Handler: chain.filter(exchange)
    Handler-->>Client: Response (+ X-Correlation-Id)
    Filter->>MDC: remove correlationId
```

Key details:

- The filter always echoes `X-Correlation-Id` on the response
  (`src/main/java/com/nexusai/platform/common/CorrelationIdWebFilter.java:27`).
- `TracingConfig` exists because MDC is thread-local while Reactor pipelines hop threads; it snapshots
  the MDC and restores it around every scheduled task
  (`src/main/java/com/nexusai/platform/config/TracingConfig.java`).
- `AiMetricsService` caches `Counter`/`Timer` instances keyed by name + tags to avoid recreating meters
  (`src/main/java/com/nexusai/platform/observability/AiMetricsService.java:41`).
- `ObservationConfig` deliberately does **not** inject `MeterRegistry` (to avoid a bean cycle) and
  documents that common tags come from `management.metrics.tags.*` in the profile YAML.

Where metrics are recorded today: `RateLimitWebFilter` increments `ai.ratelimit.total` and
`ai.ratelimit.exceeded` with a `bucket` tag
(`src/main/java/com/nexusai/platform/rate_limit/RateLimitWebFilter.java:53`). `ObservationConstants` defines
the names for chat, RAG, embedding, tool, MCP, multimodal, SQL and rate-limit meters; `AiMetricsService`
is the intended recording helper for those.

## API Specification

This feature exposes no application REST API. The operational surface is the Actuator management
endpoints (base path `/actuator`):

| Method | Path | Description |
|--------|------|-------------|
| GET | `/actuator/health` | Aggregate health; components shown always, details shown `when_authorized`. Includes `aiSqlDemo`. |
| GET | `/actuator/health/readiness` | Readiness probe (`readinessState`). |
| GET | `/actuator/health/liveness` | Liveness probe (`livenessState`). |
| GET | `/actuator/info` | Build/env info (`info.env`, `info.build` enabled). |
| GET | `/actuator/metrics` | Micrometer metrics (includes `ai.*` meters). |
| GET | `/actuator/prometheus` | Prometheus scrape format (exposed in config; requires a Prometheus registry on the classpath — see Dependencies). |
| GET | `/actuator/env` | Environment properties. |
| GET | `/actuator/loggers` | Log level management. |
| GET | `/actuator/heapdump`, `/actuator/threaddump` | JVM dumps. |

Security: `SecurityConfig` grants `permitAll` to `/actuator/health/**`, `/actuator/info`,
`/swagger-ui.html`, `/v3/api-docs/**`, `/webjars/**`, `/favicon.ico` and certain demo endpoints; all
other paths (including other Actuator endpoints) require authentication
(`src/main/java/com/nexusai/platform/security/SecurityConfig.java:37`).

Sample health response (with `show-components: always`):

```json
{
  "status": "UP",
  "components": {
    "aiSqlDemo": {
      "status": "UP",
      "details": { "database": "h2-in-memory", "readOnly": true }
    }
  }
}
```

Log pattern (console + file) embeds the correlation ID and trace/span IDs
(`src/main/resources/application.yml`):

```text
%d{yyyy-MM-dd HH:mm:ss.SSS} [%thread] %-5level %logger{36} [%X{correlationId:-no-cid}] [%X{traceId:-} %X{spanId:-}] - %msg%n
```

## Configuration

`management.*` (application.yml):

| Property | Env var | Default | Description |
|----------|---------|---------|-------------|
| `management.endpoints.web.exposure.include` | — | `health,info,metrics,env,loggers,prometheus,heapdump,threaddump` | Exposed Actuator endpoints. |
| `management.endpoints.web.base-path` | — | `/actuator` | Actuator base path. |
| `management.endpoint.health.show-details` | — | `when_authorized` | Health detail visibility. |
| `management.endpoint.health.show-components` | — | `always` | Always render health components. |
| `management.endpoint.health.probes.enabled` | — | `true` | Enable readiness/liveness probes. |
| `management.endpoint.health.group.readiness.include` | — | `readinessState` | Readiness group contents. |
| `management.endpoint.health.group.liveness.include` | — | `livenessState` | Liveness group contents. |
| `management.info.env.enabled` / `management.info.build.enabled` | — | `true` | Info contributors. |
| `management.metrics.tags.application` | — | `${spring.application.name}` | Common metric tag. |
| `management.metrics.tags.service` | — | `nexus-ai-platform` | Common metric tag. |
| `management.metrics.tags.layer` | — | `platform` | Common metric tag. |
| `management.metrics.distribution.percentiles-histogram.http.server.requests` | — | `true` | HTTP request histograms. |
| `management.tracing.sampling.probability` | `TRACING_SAMPLE_PROBABILITY` | `1.0` | Trace sampling. |
| `management.tracing.propagation.type` | — | `b3,w3c` | Propagation formats. |
| `management.observations.annotations.enabled` | — | `true` | Observation annotations. |

The Docker image sets `MANAGEMENT_SERVER_PORT=8081` (relaxed-bound to `management.server.port`), so the
management surface listens on 8081 in the container; `docker-compose.yml` healthchecks
`http://localhost:8081/actuator/health`.

Logging profile overrides: `local` sets `com.nexusai.platform: DEBUG`; `docker` sets root `WARN` and
`com.nexusai.platform: INFO`; `test` sets root `WARN`.

## Dependencies

From `build.gradle`:

- `org.springframework.boot:spring-boot-starter-actuator` — Actuator endpoints and health.
- `io.micrometer:micrometer-tracing-bridge-brave` — Micrometer Tracing backed by Brave.
- `org.springframework.boot:spring-boot-starter-webflux` — provides the `MeterRegistry` integration
  and the WebFilter pipeline.

Note: the `prometheus` endpoint is listed under `management.endpoints.web.exposure.include`, but no
`micrometer-registry-prometheus` dependency is declared in `build.gradle`, so the Prometheus scrape
endpoint is not guaranteed to be available at runtime.

## Usage

```bash
# Aggregate health (component-level, read-only AI SQL DB)
curl -s http://localhost:8080/actuator/health

# AI rate-limit counters and other metrics
curl -s http://localhost:8080/actuator/metrics | grep '"name" : "ai.'
curl -s "http://localhost:8080/actuator/metrics/ai.ratelimit.exceeded"

# Prometheus scrape (management port in Docker)
curl -s http://localhost:8081/actuator/prometheus | grep '^ai_'

# Correlate a request: send an inbound correlation id and see it echoed + logged
curl -si -H "X-Correlation-Id: demo-123" http://localhost:8080/actuator/health | grep -i x-correlation-id
```

## Testing

| Test class | Coverage |
|------------|----------|
| `src/test/java/com/nexusai/platform/observability/AiMetricsServiceTest.java` | Counter accumulation, `timed(...)` returns the value and records one sample, `recordDuration` records a timer. |
| `src/test/java/com/nexusai/platform/common/CorrelationIdWebFilterTest.java` | Response header echo, UUID generation for missing/blank header, MDC set inside the chain and cleared after (including on error). |
| `src/test/java/com/nexusai/platform/config/ConfigurationPropertiesBindingTest.java` | Property binding under the `test` profile. |

## Related

- Learning doc: [`docs/learning/12-observability.md`](../../learning/12-observability.md)
- Security feature: [`docs/features/security/README.md`](../security/README.md)
- ADR: [`docs/adr/ADR-009-AI-observability-strategy.md`](../../adr/ADR-009-AI-observability-strategy.md)
