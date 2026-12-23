# Nexus AI Platform

## 1. Project overview
.
A comprehensive, production-grade Spring AI reference application demonstrating the major capabilities of Spring AI through a well-architected, modular platform. The application serves as both a portfolio-level System Architect project and a learning platform for Spring AI, LLM integration, prompt engineering, RAG, vector databases, embeddings, tool calling, MCP, AI agents, multimodal AI, AI observability, and AI security.

**Current Phase**: All feature development phases (6–12) implemented in code; now entering the test-and-fix pass. The project is scaffolded with a modular package structure, configuration properties skeleton, and feature implementations (Chat, Streaming, Memory, Prompts, Structured AI, Tools, RAG + Advanced RAG, MCP, Multimodal, AI SQL, Embeddings, Observability, Rate Limiting, Resilience, Docker assets) follow the phased roadmap defined in the project specification.

Build system: **Gradle** (retained). Runtime stack: **Java 25**, **Spring Boot 4.1.0**, **Spring WebFlux** (reactive), **Redis Stack**, **Google Gemini** (initial LLM provider via Spring AI).

## 2. Architecture

The platform follows a layered, capability-organized architecture with clear separation between Controller → Application Service → Domain / AI Service → Infrastructure layers. The codebase is organized by domain (chat, memory, prompt, rag, embedding, vectorstore, tools, mcp, multimodal, structured, sql, observability, admin, security, common, config, exception, controller, dto, model) rather than a monolithic service.

Provider-specific code is isolated behind Spring AI abstractions so that the LLM provider (Google Gemini, OpenAI, Azure OpenAI, Anthropic, Ollama, or any OpenAI-compatible model) can be swapped without leaking into business logic. Redis is the initial vector store, abstracted behind a `vectorstore` module so PGVector, Qdrant, Pinecone, Milvus, OpenSearch, or Elasticsearch can be introduced later.

TBD Phase 2+: Container diagram, component diagram, and detailed per-module architecture notes in `docs/architecture/`.

## 3. Technology stack

| Layer | Technology |
|-------|-----------|
| Language | Java 25 |
| Framework | Spring Boot 4.1.0 |
| AI Abstraction | Spring AI 2.0.0-SNAPSHOT |
| Build | Gradle (wrapper included) |
| Web | Spring WebFlux (reactive) |
| Validation | Jakarta Bean Validation / Spring Boot Starter Validation |
| Security | Spring Security + OAuth2 Resource Server (JWT) |
| Observability | Spring Boot Actuator, Micrometer, Micrometer Tracing (Brave bridge) |
| Caching / Vector / Memory | Redis Stack (Spring Data Redis Reactive + Spring AI Redis Store) |
| Initial LLM Provider | Google Gemini (via `spring-ai-starter-model-google-genai`) |
| JSON | Jackson (Spring Boot Starter JSON) |
| Testing | JUnit 5, Mockito, Spring Boot Test, Reactor Test, Testcontainers (Redis) |
| API Docs | Springdoc OpenAPI 3.0.3 (WebFlux UI), configured via `OpenApiConfig` |
| Resilience | Reactor-native timeouts + bounded retries (`AiResilienceService`); Resilience4j annotations deferred |
| Docker / Compose | COMPLETE (Phase 12) |

## 4. Feature list

Feature status reflects the phased implementation plan. Completed or scaffolded items are marked accordingly.

| Feature | Status | Phase |
|---------|--------|-------|
| Modular architecture & package structure | SCAFFOLDED | Phase 1 |
| Configuration properties skeleton (AI, JWT, MCP, Memory, RAG, Rate limit) | SCAFFOLDED | Phase 1 |
| Exception hierarchy (SwBpmJsonApiException + subtypes + ApiError + ErrorCode) | COMPLETE | Phase 1 |
| Correlation ID WebFilter (MDC propagation) | COMPLETE | Phase 1 |
| Observability metric name constants | COMPLETE | Phase 1 |
| Basic Chat | COMPLETE | Phase 3 |
| Streaming Chat (SSE) | COMPLETE | Phase 3 |
| Chat Memory (Redis-backed, bounded) | COMPLETE | Phase 3 |
| Prompt Templates (externalized `.st` files) | COMPLETE | Phase 3 |
| Structured Output / Entity Extraction | COMPLETE | Phase 4 |
| Classification | COMPLETE | Phase 4 |
| Summarization | COMPLETE | Phase 4 |
| Tool Calling (Calculator, Weather, DateTime, Customer, Product) | COMPLETE | Phase 5 |
| Safe Database Tools (allowlisted operations) | COMPLETE | Phase 5 |
| Document Ingestion (JSON + Multipart upload: TXT/Markdown/HTML) | COMPLETE | Phase 6 |
| Document Chunking (configurable size / overlap) | COMPLETE | Phase 6 |
| Embeddings Service (with fallback + cache) | COMPLETE | Phase 6 |
| Redis Vector Store Integration (starter wired; runtime embedding bean pending) | SCAFFOLDED | Phase 6 |
| Semantic Search + Metadata Filtering | COMPLETE | Phase 6 |
| RAG Query + Rich Citations (page/chunk/snippet/tenant/category) | COMPLETE | Phase 6 |
| Advanced RAG (rewrite, multi-query, rerank, compression, conversational) | COMPLETE | Phase 7 |
| MCP Server/Client surface (tools, resources, prompts + discovery) | COMPLETE | Phase 8 |
| Multimodal AI (image + text analysis endpoint) | COMPLETE | Phase 9 |
| AI SQL (NL → validated read-only SQL → NL answer) | COMPLETE | Phase 10 |
| Rate Limiting, Embedding Caching, Resilience Retry Wrappers | COMPLETE | Phase 11 |
| JWT-based Authentication & Role Authorization (USER / ADMIN / AI_OPERATOR) | COMPLETE | Phase 2 |
| Global Exception Handling & API Error Responses | COMPLETE | Phase 2 |
| Actuator & Micrometer Metrics/Tracing wiring | COMPLETE | Phase 11 |
| Dockerfile & Docker Compose (app + Redis Stack) | COMPLETE | Phase 12 |
| Testcontainers Redis helper configuration | COMPLETE | Phase 12 |
| Sample documents for ingestion (policy/handbook/guide/catalog) | COMPLETE | Phase 12 |
| Learning docs & ADRs in `docs/` | COMPLETE | Phase 13 |

## 5. Configuration

Configuration is externalized via Spring profiles under `src/main/resources/`:

- `application.yml` — defaults & shared settings
- `application-local.yml` — local development overrides
- `application-docker.yml` — containerized / Docker Compose overrides
- `application-test.yml` — test-specific overrides

All sensitive or environment-specific values are read from environment variables (never hardcoded). The existing properties classes under `config/` (`AiProperties`, `JwtProperties`, `McpProperties`, `MemoryProperties`, `RagProperties`, `RateLimitProperties`) are the typed configuration entry points and are bound via `@ConfigurationProperties`.

TBD Phase 2+: full property documentation per module and sample values for each profile.

## 6. Environment variables

| Variable | Purpose | Default |
|----------|---------|---------|
| `SPRING_AI_GOOGLE_GENAI_API_KEY` | Google Gemini chat API key (Google provider) | (required for real chat) |
| `SPRING_AI_GOOGLE_GENAI_EMBEDDING_API_KEY` | Google Gemini embedding API key | (reuses chat key if unset) |
| `AI_MODEL` | Primary chat/LLM model ID | provider default |
| `AI_EMBEDDING_MODEL` | Embedding model ID | provider default |
| `REDIS_HOST` | Redis Stack host | `localhost` |
| `REDIS_PORT` | Redis Stack port | `6379` |
| `REDIS_PASSWORD` | Redis password, if any | (unset) |
| `JWT_SECRET` | JWT signing secret for resource server | (recommended for security) |
| `JWT_ISSUER_URI` | Expected JWT issuer URI for OAuth2 resource server | (optional; enables JWT authn) |
| `MCP_SERVER_URL` | External MCP server URL, if MCP client is used | (optional) |
| `AI_TIMEOUT_MS` | LLM call timeout in milliseconds | `30000` |
| `RAG_CHUNK_SIZE` | Document chunk size (chars, per splitter) | `1000` |
| `RAG_CHUNK_OVERLAP` | Chunk overlap | `200` |
| `MEMORY_MAX_MESSAGES` | Max messages kept per conversation | `20` |
| `MEMORY_TTL_SECONDS` | Conversation TTL | `3600` |
| `RATE_LIMIT_PER_MINUTE` | Per-user AI endpoint rate limit default | `60` |

TBD Phase 2+: validate required keys at startup via fail-fast configuration; add per-profile `.env` templates.

## 7. Redis setup

Redis Stack (which includes RediSearch / RedisJSON / vector search) is the required backing store for:

- Vector storage (semantic search over ingested documents)
- Chat conversation memory
- Caching (embeddings, repeated queries, lookup data)
- Optional distributed rate limiting

**Local setup (manual):**
1. Install Redis Stack (Homebrew on macOS, Docker, or official binaries).
2. Verify vector search module is loaded: `redis-cli MODULE LIST` should show `search`.
3. Set `REDIS_HOST` / `REDIS_PORT` / `REDIS_PASSWORD` as needed.

**Docker setup (recommended):** A `docker-compose.yml` starts Redis Stack alongside the application with a single command:

```bash
docker compose up -d
docker compose down
```

TBD Phase 6+: Redis Vector Store index configuration, naming conventions, and dimension alignment with the embedding model.

## 8. LLM setup

Initial provider: **Google Gemini** via `spring-ai-starter-model-google-genai`.

1. Obtain a Google AI Studio API key.
2. Export it: `export SPRING_AI_GOOGLE_GENAI_API_KEY=your-key-here`.
3. (Optional) Export embedding key: `export SPRING_AI_GOOGLE_GENAI_EMBEDDING_API_KEY=your-key-here`.
4. Select a model (optional): `export AI_MODEL=gemini-2.0-flash` (or equivalent supported ID).

The application is architected to support additional providers (OpenAI, Azure OpenAI, Anthropic, Ollama, OpenAI-compatible) by swapping the Spring AI starter dependency and configuring the corresponding properties. No provider-specific code leaks into the `chat/`, `rag/`, `tools/`, etc., domain modules.

TBD Phase 3+: per-provider configuration examples and provider-abstraction wiring notes.

## 9. MCP setup

MCP (Model Context Protocol) support is planned for Phase 8: an MCP Server exposing tools/resources/prompts, and an MCP Client capable of connecting to external MCP servers.

Skeleton:
- `McpProperties` class exists for server list configuration.
- Target configuration shape (once implemented):
  ```yaml
  mcp:
    servers:
      - name: demo-server
        url: ${MCP_SERVER_URL}
  ```
- Exposed MCP tools planned: `getCustomer`, `searchCustomers`, `calculate`, `getWeather`, `searchProducts`.
- Exposed MCP resources planned: `customer://{id}`, `product://{id}`, `documentation://spring-ai`.
- Exposed MCP prompts planned: `customer-summary`, `product-analysis`, `technical-analysis`.

Implemented: `/api/v1/mcp/*` endpoints expose discovery + tool invocation + resource resolution + prompt resolution. Configuration list under `mcp.servers` is reported as registered.

## 10. Running locally

Prerequisites:
- JDK 25 (configured via Gradle toolchain; a compatible JDK will be auto-provisioned if missing).
- Redis Stack running locally on `localhost:6379` (or adjust via env vars).
- A valid Google Gemini API key exported as `AI_API_KEY`.

Commands (from repository root):

```bash
# Compile the project
./gradlew compileJava

# Run tests (does NOT require LLM API key; uses mocks & Testcontainers where applicable)
./gradlew test

# Boot the application with the 'local' profile
AI_API_KEY=your-key ./gradlew bootRun --args='--spring.profiles.active=local'
```

TBD Phase 3+: health check URL, first smoke-test request to `/api/v1/chat`, etc.

## 11. Running with Docker

Deliverables implemented:
- `Dockerfile` producing an Eclipse Temurin Java 25 JRE Alpine-based image for the Spring Boot WebFlux application.
- `docker-compose.yml` orchestrating the Spring app + Redis Stack with shared network, healthchecks, and environment-variable driven configuration.

Usage:

```bash
# Build the jar first (required before building the image)
./gradlew clean bootJar

# Start
docker compose up -d

# Tail logs
docker compose logs -f app

# Stop
docker compose down
```

## 12. Running tests

The project uses JUnit 5, Spring Boot Test, Reactor Test, and Testcontainers (for Redis-backed integration tests). Normal CI tests do NOT call real LLM providers — an optional `integration-ai` profile will be provided for real-provider testing.

```bash
# All unit + integration tests (Redis tests use Testcontainers; no LLM calls by default)
./gradlew test

# With optional AI integration profile (real provider calls)
./gradlew test -Dspring.profiles.active=integration-ai
```

TBD Phase 3+: test coverage reports, integration test module conventions, Testcontainers reuse notes.

## 13. API documentation

REST APIs are documented with OpenAPI / Swagger UI and grouped by capability: Chat, RAG, Documents, Embeddings, AI, Tools, MCP, Memory, Admin, Health.

Enabled via `springdoc-openapi-starter-webflux-ui:3.0.3` (Boot 4-compatible). The OpenAPI document is published by `OpenApiConfig` (Bearer-JWT security scheme) and Swagger UI is served by Springdoc; annotate each new endpoint with summary, description, request/response schemas, and error responses.

## 14. Example requests

Implemented endpoints (curl/HTTPie friendly):

```
POST /api/v1/auth/token
GET  /api/v1/admin/info          (requires ROLE_ADMIN)
POST /api/v1/chat
POST /api/v1/chat/stream
POST /api/v1/chat/conversation
GET  /api/v1/chat/conversations/{conversationId}
DELETE /api/v1/chat/conversations/{conversationId}
POST /api/v1/ai/extract
POST /api/v1/ai/summarize
POST /api/v1/ai/classify
POST /api/v1/ai/image-analyze
POST /api/v1/ai/sql
POST /api/v1/embeddings
GET  /api/v1/embeddings/metadata
POST /api/v1/rag/documents
POST /api/v1/rag/documents/upload  (multipart/form-data; part name: file)
GET  /api/v1/rag/documents
DELETE /api/v1/rag/documents/{documentId}
POST /api/v1/rag/query
POST /api/v1/rag/query/advanced
GET  /api/v1/rag/query/explain
POST /api/v1/tools/chat
GET  /api/v1/mcp/discovery
GET  /api/v1/mcp/tools
POST /api/v1/mcp/tools/{toolName}/invoke
GET  /api/v1/mcp/resources
POST /api/v1/mcp/resources/resolve
GET  /api/v1/mcp/prompts
POST /api/v1/mcp/prompts/resolve
```

Request bodies, expected response shapes including `ApiError` for 4xx/5xx cases, and notes on conversation IDs, top-K, and metadata filters align with the DTO records in `com.nexusai.platform.dto`.

## 15. Architecture diagrams

TBD Phase 1 & 13 (C4 diagrams using Mermaid). Minimum set:

1. **Context Diagram** — Users, external systems, AI providers, Redis, MCP servers.
2. **Container Diagram** — Nexus AI Platform (WebFlux app), Redis Stack, optional React frontend.
3. **Component Diagram** — Per-module breakdown (chat, rag, tools, mcp, vectorstore, embedding, memory, structured, multimodal, sql, observability, security) and their dependencies.

Refer to `docs/architecture/` (to be populated) and the PROJECT_SPEC for target Mermaid skeletons.

## 16. Security considerations

Security is implemented in layers per the PROJECT_SPEC:

- **Authentication & Authorization**: JWT-based via Spring Security + OAuth2 Resource Server. Roles: `USER`, `ADMIN`, `AI_OPERATOR`. `/api/v1/admin/**` requires `ADMIN`. TBD Phase 2.
- **Input Validation**: Jakarta Bean Validation on all request DTOs at the controller boundary; service-layer precondition checks for internal callers. TBD Phase 2.
- **Secrets**: No hardcoded keys. All credentials via environment variables. Never logged. (Rule enforced in Phase 1 scaffold.)
- **AI-specific threats**: TBD later phases — prompt injection mitigations for retrieved content, tool-call input validation & authorization, RAG document provenance tracking, structured output schema validation before response, and tenant isolation via `tenantId` metadata filters.
- **AI SQL security**: TBD Phase 10 — write-rejecting SQL parser + read-only DB credentials + table/column allowlist + query timeout + result-size limit.

## 17. Production considerations

The platform is designed with production concerns in mind from the start. Even in Phase 1, choices bias toward horizontal scalability and safe operations:

- **Stateless APIs**: REST endpoints are stateless; shared state lives in Redis (conversations, vectors, cache, rate limits) → horizontal scaling by adding more app instances.
- **Bounded state**: Conversation history has `max-messages` + TTL. RAG context window is bounded. Vector index growth is tracked.
- **Resilience**: TBD Phase 2/11 — timeouts on every LLM/HTTP/DB call; retries limited to transient failures (HTTP 429, 5xx, timeouts, connection errors); circuit breaker for degraded downstream dependencies; explicit fallback logic where appropriate.
- **Observability**: TBD Phase 11 — Actuator health (includes Redis/LLM liveness), Micrometer metrics named in `ObservationConstants`, Micrometer Tracing (Brave), correlation IDs via `X-Correlation-Id` header + SLF4J MDC, structured AI request logs (correlationId, requestId, conversationId, operation, model, latency, token usage, status — no full prompts/responses by default).
- **Rate limiting & cost**: TBD Phase 11 — configurable per-user rate limits on expensive endpoints (`/chat`, `/chat/stream`, `/rag/query`, `/embeddings`, `/image-analyze`) to control token spend and abuse.
- **Tenant readiness**: Metadata fields (`tenantId`, `documentId`, `category`, etc.) are reserved in the design so that retrieval never leaks documents across tenants; full enforcement TBD.

## 18. Known limitations

Current (post-code-phase) limitations:

- **Resilience wired into AI services**: `AiResilienceService` provides Reactor-native timeouts + bounded retries (transient-only) and is injected by chat, streaming, structured-output, tool, and RAG services. Resilience4j annotations remain deferred until a Boot 4-compatible release exists.
- **Springdoc OpenAPI wired**: `OpenApiConfig` publishes the OpenAPI document with a Bearer-JWT security scheme; Swagger UI is served via `springdoc-openapi-starter-webflux-ui:3.0.3`.
- **Global `@ControllerAdvice` implemented**: `GlobalExceptionHandler` exists; controller tests verify error mapping.
- **`CorrelationIdWebFilter` registered as `@Component`**: MDC-based correlation ID propagation is in place.
- **MCP surface implemented**: Tools/resources/prompts registries + discovery + invocation endpoints under `/api/v1/mcp/*`.
- **Sample documents provided**: `sample-documents/` contains `company-policy.md`, `employee-handbook.md`, `spring-ai-guide.md`, `product-catalog.md`.
- **Redis vector store partial wiring**: Redis starter is in `build.gradle`; test/local/docker profiles exclude `RedisVectorStoreAutoConfiguration` until an `EmbeddingModel` bean is guaranteed by the chosen provider profile. The in-memory retrieval + embedding service cover the RAG behavior end-to-end.
- **Java 25 & Spring Boot 4.1.0**: Spring Boot is on the latest stable release (`4.1.0`). Spring AI remains on `2.0.0-SNAPSHOT` (pulled from the Spring snapshot repository) until a stable Spring AI release compatible with Spring Boot 4.1.0 is available; the `build.gradle` explicitly calls out deferred integrations rather than inventing or downgrading.

## 19. Future enhancements

Enhancements beyond the base PROJECT_SPEC and late-phase items to consider after v1.0:

- **Frontend**: React UI consuming the documented REST APIs — pages for Chat, Streaming Chat, RAG, Documents, Vector Search, Tools, MCP, Structured Output, Image Analysis, AI SQL, Observability. PROJECT_SPEC §46 (Phase-capacity dependent).
- **Alternative vector stores**: PGVector, Qdrant, Pinecone, Milvus, OpenSearch, Elasticsearch — behind the existing `vectorstore/` abstraction.
- **Additional LLM providers**: First-class profiles for OpenAI, Azure OpenAI, Anthropic, Ollama, and generic OpenAI-compatible endpoints.
- **Advanced RAG variants**: HyDE (hypothetical document embeddings), query routing, self-query retrieval, graph-augmented RAG, retrieval evaluators.
- **Workflow / Agent orchestration**: Composition of multi-step AI workflows beyond single tool-call loops.
- **AI guardrails service**: Input/output policy evaluation, PII detection & redaction, prompt-injection classifier.
- **Fine-grained RBAC + ABAC**: Per-endpoint and per-tool authorization policies tied to `AI_OPERATOR` role and organization/department scopes.
- **Multi-tenancy enforcement**: Full tenant isolation at retrieval, conversation, rate-limit, and observability dimensions; tenant-scoped vector index namespaces.
- **Batch embedding pipeline**: Async, backpressured document ingestion queue with progress tracking & idempotent retries.
- **Cost & usage dashboards**: Per-tenant / per-user token consumption, LLM latency percentiles, RAG retrieval quality metrics, tool-call failure rates — exposed via Actuator/Prometheus and visualized in Grafana.
- **Blue/green & canary deployment notes**: Infrastructure-as-code templates for Kubernetes/Ecs, including Redis persistence, observability sidecars, and secret management (Vault / AWS Secrets Manager).
