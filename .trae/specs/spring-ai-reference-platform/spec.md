# Nexus AI Platform - Product Requirements Document

## Overview
- **Summary**: Upgrade and expand the existing minimal Spring Boot + Google Gemini chat application into a comprehensive, production-grade **Nexus AI Platform** demonstrating all major Spring AI capabilities through a well-architected, modular enterprise Java application.
- **Purpose**: Serve as both a production-quality reference architecture for enterprise Java/Spring developers building AI-enabled applications, and as a portfolio-level System Architect learning platform covering Chat, RAG, Vector Stores, Tool Calling, MCP, Structured Output, Multimodal AI, Observability, Security, and more.
- **Target Users**: Enterprise Java/Spring architects, senior backend engineers, AI application developers, students learning Spring AI and production AI patterns.

## Goals
- G1: Deliver a modular, layered Spring Boot 4.1.0-SNAPSHOT + Java 25 application with clear separation of concerns (Controller → Application Service → Domain/AI Service → Infrastructure).
- G2: Cover the full feature matrix from the PROJECT_SPEC: Chat, Streaming, Memory, Prompts, Structured Output, Summarization/Classification, Embeddings, Redis Vector Store, RAG (basic + advanced), Tool Calling, MCP (Server + Client), Multimodal, AI SQL, Security, Observability, Docker.
- G3: Use Spring AI as the exclusive AI abstraction layer with provider-agnostic code (no provider-specific APIs leaked beyond configuration boundaries).
- G4: Provide production-grade cross-cutting concerns: Global error handling, Jakarta validation, JWT security, rate limiting, resilience (timeouts/retries/circuit breakers), Micrometer observability, structured logging with correlation IDs.
- G5: Full Phase 1–Phase 13 implementation in dependency order, per the PROJECT_SPEC phasing, with compile + test verification after each phase.
- **G6 (User directive)**: Rename the application, Gradle root project, Maven artifact coordinates, and `spring.application.name` from the current generic `sample` / `spring-ai` to the descriptive name **`nexus-ai-platform`** (artifact group stays `com.nexusai` per existing layout).

## Non-Goals
- NG1: A React or frontend UI is explicitly deferred until the backend is fully stable (Phase 46 of PROJECT_SPEC marks it "if implementation capacity allows"). Backend APIs come first.
- NG2: Full multi-tenancy enforcement at row/tenant level (architecture must be ready per §52, but enforcement is not implemented in Phase 1–Phase 12).
- NG3: Replacing Spring AI abstractions with direct provider SDK usage. Provider SDK calls are forbidden outside Spring AI integration.
- NG4: Downgrading Java (25) or Spring Boot (4.1.0-SNAPSHOT) versions. Any compatibility issue must be documented as a blocker, not silently worked around with version changes.
- **NG5 (User directive)**: No migration of the build system from Gradle to Maven. PROJECT_SPEC §2 lists Maven as preferred, but user explicitly requested retaining Gradle; this decision is documented and binding for all phases.

## Background & Context

### Repository Baseline (Inspected 2026-09-14)
- **Current build**: Gradle (build.gradle + Gradle wrapper 9.x), Spring Boot 4.1.0-SNAPSHOT, Spring AI BOM 2.0.0-SNAPSHOT, Java 25 toolchain, Google GenAI starter, WebFlux, Actuator, Lombok.
- **Current project identity**:
  - `settings.gradle` `rootProject.name = 'sample'` (non-descriptive).
  - `build.gradle` `group = 'com.nexusai'`, `version = '0.0.1-SNAPSHOT'`.
  - `spring.application.name = spring-ai` in application.properties.
  - **User directive**: rename to `nexus-ai-platform` everywhere.
- **Current code**:
  - [NexusAiApplication.java](file:///c:/learning-workspace/sample/src/main/java/com/agent/sample/NexusAiApplication.java) — Minimal @SpringBootApplication.
  - [ChatController.java](file:///c:/learning-workspace/sample/src/main/java/com/agent/sample/controller/ChatController.java) — Basic `/api/chat` (String body) and `/api/chat/helloGemeni` (JSON). Uses inline inner classes for DTOs; imports non-existent `org.springframework.ai.chat.client.ResponseEntity`; no `@Valid`; no global error handler.
  - [GeminiService.java](file:///c:/learning-workspace/sample/src/main/java/com/agent/sample/service/GeminiService.java) — Uses `ChatClient.Builder`; hard `RuntimeException` throw; no retry/timeout; no structured logging.
  - [StreamingController.java](file:///c:/learning-workspace/sample/src/main/java/com/agent/sample/controller/StreamingController.java), [PostService.java](file:///c:/learning-workspace/sample/src/main/java/com/agent/sample/service/PostService.java), [Post.java](file:///c:/learning-workspace/sample/src/main/java/com/agent/sample/dto/Post.java), [Employee.java](file:///c:/learning-workspace/sample/src/main/java/com/agent/sample/dto/Employee.java) — Present but not aligned with PROJECT_SPEC endpoints / DTO boundaries.
  - [WebclientConfig.java](file:///c:/learning-workspace/sample/src/main/java/com/agent/sample/config/WebclientConfig.java) — Custom WebClient builder; needs review after starters added.
- **Configuration**: [application.properties](file:///c:/learning-workspace/sample/src/main/resources/application.properties) contains a **hardcoded Google GenAI API key** (§6 of PROJECT_SPEC and §Security of spring-ai.md forbid committed secrets).
- **Build system**: PROJECT_SPEC §2 mentions Maven. User explicitly directed (2026-09-14) to **retain Gradle and not migrate**. Decision documented in ADR-003 companion + OQ-2 resolved below.
- **Package conflict**: PROJECT_SPEC §4.1 suggests `com.example.springai`; spring-ai.md + current code use `com.nexusai.platform`. **Decision**: keep `com.nexusai.platform` as root package (per spring-ai.md) but organize the sub-packages exactly per PROJECT_SPEC §4.1 (`chat/`, `memory/`, `rag/`, etc. under `com.nexusai.platform`).

### Dependency Compatibility Pre-Assessment (Phase 1 Step 3)
| Item | Required | Current | Risk |
|---|---|---|---|
| Java | 25 | 25 (toolchain declared) | **HIGH**: Java 25 is not yet GA; Gradle toolchain download may fail on machines without EA builds. Must document. |
| Spring Boot | 4.1.0-SNAPSHOT | 4.1.0-SNAPSHOT | **HIGH**: Snapshot; API churn possible. Every Spring AI API must be verified against the resolved BOM (Rule 1 of §55). |
| Spring AI | 2.0.0-SNAPSHOT (BOM) | 2.0.0-SNAPSHOT | **HIGH**: Snapshot. MCP, Structured Output, Redis VS APIs may differ from older examples. No API invention allowed. |
| Build system | Gradle (user override of §2) | Gradle | LOW: Already present. Upgrade only wrapper/plugins if needed for Java 25. |
| Redis Vector Store | Required by §16/17 | Not present | LOW: Spring AI Redis starter exists; will add `implementation "org.springframework.ai:spring-ai-starter-store-redis"` + Docker Compose. |
| Google Gemini (initial provider) | Required by spring-ai.md | `spring-ai-starter-model-google-genai` | LOW: Present and correctly scoped. |

**§3 (Critical Compatibility) Action**: During Phase 1, immediately after updating `build.gradle` + `settings.gradle`, run `./gradlew dependencies` + `./gradlew compileJava compileTestJava`; if Spring AI classes referenced in subsequent phases do not exist at that point, stop and record a blocker rather than inventing APIs.

## Functional Requirements
The full functional scope is defined by §7–§43 of [Nexus AI Platform — PROJECT_SPEC.md](file:///c:/learning-workspace/sample/.trae/rules/specs/Spring%20AI%20Reference%20Platform%20%E2%80%94%20PROJECT_SPEC.md). For this PRD they are enumerated as numbered FRs mapped to spec sections:

- **FR-1 Chat Module (§8)**: `ChatService`, `ChatController`, `ChatRequest/Response`, `StreamingChatService` with endpoints `POST /api/v1/chat`, `POST /api/v1/chat/stream` (SSE), `POST /api/v1/chat/conversation`, `GET /api/v1/chat/conversations/{id}`, `DELETE /api/v1/chat/conversations/{id}`. Support system prompt, conversationId, model selection, temperature, max tokens; no Spring AI internals exposed in DTOs.
- **FR-2 Streaming Chat (§9)**: Progressive Server-Sent Event delivery on `/api/v1/chat/stream` with errors, timeout, disconnect, and cancellation handling.
- **FR-3 Conversation Memory (§10)**: `ConversationMemoryService` backing store with Redis TTL, max messages (default 20), TTL 3600s, bounded history.
- **FR-4 Prompt Management (§11)**: `src/main/resources/prompts/*.st` templates (chat-system, rag-system, summarization, classification, sql-generation) loaded via PromptTemplate; no hardcoded reusable prompts in Java.
- **FR-5 Structured Output (§12)**: `POST /api/v1/ai/extract` producing strongly-typed Java objects via Spring AI structured output (no manual JSON parsing).
- **FR-6 Summarization (§13)**: `POST /api/v1/ai/summarize` with modes SHORT/DETAILED/BULLET/EXECUTIVE using prompt templates.
- **FR-7 Classification (§14)**: `POST /api/v1/ai/classify` returning {category, priority, confidence} structured output.
- **FR-8 Embeddings (§15)**: `EmbeddingService` + `EmbeddingController`, `POST /api/v1/embeddings`. Model-configurable. Default response does not return massive raw vectors.
- **FR-9 Vector Store Abstraction (§16)**: Abstraction around vector storage; initial implementation Redis Vector Store; business logic never imports Redis classes directly.
- **FR-10 Redis + Docker Compose (§17)**: `docker-compose.yml` with Redis Stack; host/port via env vars; used for vector storage, similarity search, memory, cache, rate limit.
- **FR-11 Document Ingestion (§19)**: `POST /api/v1/rag/documents`, `POST /api/v1/rag/documents/upload`, `GET /api/v1/rag/documents`, `DELETE /api/v1/rag/documents/{id}`. TXT/PDF/Markdown/HTML via Spring AI readers.
- **FR-12 Configurable Chunking (§20)**: `rag.chunking.chunk-size=1000`, `overlap=200`. Metadata stored: documentId, fileName, contentType, source, pageNumber, category, tenantId, createdAt.
- **FR-13 RAG Query (§21)**: `POST /api/v1/rag/query` → {answer, sources[]}. Prompt instructs model to answer only from context; explicit "insufficient information" fallback.
- **FR-14 Advanced RAG (§22)**: Extensible hooks for Query Rewriting, Multi-query Retrieval, Metadata Filtering (category/HR/Finance), Reranking abstraction, Context Compression, Conversational RAG composition.
- **FR-15 RAG Citations (§23)**: Source metadata DTO includes documentId, fileName, page, chunkId, score. No vector-store internals leaked.
- **FR-16 Tool Calling (§24/25)**: `CalculatorTool`, `WeatherTool`, `DateTimeTool`, `CustomerTool`, `ProductSearchTool`; LLM decides invocation; max tool calls per request; input validation; timeout; safe error handling; no tool loops.
- **FR-17 Database Tool (§26)**: Allowlisted operations only (getCustomerById, searchCustomers, getProductById). No arbitrary SQL.
- **FR-18 AI SQL Pipeline (§27)**: NL → LLM → SQL → Validation (reject INSERT/UPDATE/DELETE/DROP/ALTER/TRUNCATE/CREATE/MERGE) → Read-only execute → Result → LLM → NL answer. Read-only creds, table/column allowlist, timeout, max rows.
- **FR-19 MCP Server (§28)**: Expose MCP tools getCustomer/searchCustomers/calculate/getWeather/searchProducts; MCP Resources customer://{id}/product://{id}/documentation://spring-ai; MCP Prompts customer-summary/product-analysis/technical-analysis. Connection instructions documented.
- **FR-20 MCP Client (§29)**: Configurable external MCP servers under `mcp.servers[]`; connect; discover tools/resources/prompts; expose to AI layer; LLM invokes MCP tools.
- **FR-21 Multimodal (§30)**: `POST /api/v1/ai/image-analyze` with image + text question. Provider config isolated.
- **FR-22 Security (§31)**: Spring Security + JWT; roles USER/ADMIN/AI_OPERATOR; `/api/v1/admin/**` requires ADMIN; no passwords/keys/JWTs logged.
- **FR-23 Validation (§32)**: Jakarta Bean Validation on all DTOs; file size/type; topK bounds; prompt length; conversation IDs; pagination.
- **FR-24 Error Handling (§33)**: `GlobalExceptionHandler` / `@ControllerAdvice` (or WebFlux equivalent), `ApiError`, `ErrorCode`. Consistent envelope {timestamp, status, code, message, path}. Stack traces hidden.
- **FR-25 Resilience (§34)**: Timeouts; retries only on transient (429/5xx/timeout/connect); circuit breakers; fallbacks. No blind retries of LLM calls.
- **FR-26 Rate Limiting (§35)**: Configurable limits on /chat, /chat/stream, /rag/query, /embeddings, /image-analyze. Redis distributed rate limit preferred.
- **FR-27 Caching (§36)**: Redis caching for embeddings, frequent repeat queries, lookup data. Not chat responses.
- **FR-28 Observability (§37/38)**: Actuator + Micrometer + Tracing. Metrics ai.chat.requests/latency, ai.rag.*, ai.embedding.*, ai.tool.calls, ai.mcp.calls. Correlation ID per request. Structured AI logging (correlationId, requestId, conversationId, operation, model, latency, tokenUsage, status) — no full prompts/responses by default; configurable detailed mode.
- **FR-29 OpenAPI (§39)**: Swagger with groups Chat/RAG/Documents/Embeddings/AI/Tools/MCP/Memory/Admin/Health. Endpoint summaries, request/response, error docs.
- **FR-30 Testing (§40-43)**: Unit tests (ChatService/RagService/…) via JUnit5 + Mockito. Controller tests via MockMvc/WebTestClient. Integration tests via Testcontainers (real Redis). AI provider tests under optional `integration-ai` profile only.
- **FR-31 Sample Documents (§44)**: `src/main/resources/sample-documents/` with company-policy.md, employee-handbook.md, spring-ai-guide.md, product-catalog.md. Ingestion mechanism.
- **FR-32 Docker (§45)**: `Dockerfile` + `docker-compose.yml` (app + Redis Stack). `docker compose up -d` / `docker compose down` instructions.
- **FR-33 Documentation (§47-49)**: docs/architecture/, docs/learning/, docs/adr/ subtrees. C4 Context/Container/Component diagrams (Mermaid). ADR-001 through ADR-010 created with Context/Decision/Alternatives/Trade-offs/Consequences.

## Non-Functional Requirements
- **NFR-1 Modular architecture (PROJECT_SPEC §4.1)**: Package structure `com.nexusai.platform.{config,security,common,exception,controller,dto,model,chat,memory,prompt,rag,embedding,vectorstore,tools,mcp,multimodal,structured,sql,observability,admin}`. No monolithic `AiService`.
- **NFR-2 Layered architecture (§5)**: Controllers thin; no business logic in controllers. Controller → Application Service → Domain/AI Service → Infrastructure.
- **NFR-3 Configuration (§6)**: `@ConfigurationProperties` beans. Profiles: `application.yml`, `application-local.yml`, `application-docker.yml`, `application-test.yml`. All secrets via env vars; no defaults that mask missing required security configs (fail-fast).
- **NFR-4 DTO boundary (spring-ai.md + §8 + Rule 9)**: REST never returns/persists Spring AI internals or JPA entities. DTO in/out only.
- **NFR-5 Constructor injection (Rule 8)**: `final` fields; no `@Autowired` field injection for required dependencies.
- **NFR-6 No hardcoded secrets (Rule 7 + spring-ai.md)**: Zero API keys/credentials in versioned `.properties/.yml`.
- **NFR-7 Compile frequently (Rule 3)**: After each phase `./gradlew clean test` passes before next phase starts.
- **NFR-8 No fake implementations (Rule 5)**: No placeholder classes pretending to implement; if Spring AI API missing, document and block.
- **NFR-9 Definition of Done (§56)**: For each feature: Implementation + REST demo + Unit tests + (where applicable) Integration tests + Config + Documentation + Error handling + Logging + Validation.
- **NFR-10 Production considerations (§50/51/52/53)**: Stateless REST; bounded history/context; async ingestion; timeouts; pooling; prompt/tool/RAG-poisoning considerations in design; tenantId threaded through metadata.
- **NFR-11 Descriptive project identity (G6)**: `rootProject.name`, `base.archivesName`, `spring.application.name`, and top-level README title all use `nexus-ai-platform` (no `sample` or generic `spring-ai`).

## Constraints
- **Technical**:
  - Java 25 (no downgrade).
  - Spring Boot `4.1.0-SNAPSHOT` (no downgrade).
  - Spring AI `2.0.0-SNAPSHOT` BOM (managed versions only; no direct pinned versions for Spring AI artifacts unless BOM absent).
  - **Gradle build system (binding user directive, 2026-09-14)**: Retain Gradle; do not migrate to Maven despite PROJECT_SPEC §2 mentioning Maven. Documented as an explicit override; all commands, CI, docs use `./gradlew`.
  - Google Gemini as initial AI provider; architecture must allow adding OpenAI/Azure/Gemini/Anthropic/Ollama/OpenAI-compatible via config only.
  - Redis Stack vector store initial impl; abstraction must allow PGVector/Qdrant/Pinecone/Milvus later.
  - Lombok allowed (per spring-ai.md).
  - Server-Sent Events for streaming; not WebSocket.
  - Executable JAR packaging (not WAR). The Single Window WAR requirement is for a separate unrelated project family.
- **Business**:
  - Phase-gated development per §54. Spec Mode queue begins with **Phase 1 only**. Subsequent phases only after user approval.
  - Acceptance Tests §57 workflows must pass at end.
- **Dependencies**:
  - Requires local Docker for Redis Stack (docker-compose) and Testcontainers tests.
  - Requires a valid Google GenAI API key provided via environment variable `SPRING_AI_GOOGLE_GENAI_API_KEY`.
  - Requires Java 25 EA/GA toolchain available locally; Gradle toolchain download must succeed.

## Assumptions
- A1: Spring Boot 4.1.0-SNAPSHOT + Spring AI 2.0.0-SNAPSHOT snapshots are resolvable from `https://repo.spring.io/snapshot` at time of build.
- A2: Java 25 toolchain is installable via Gradle `java.toolchain.languageVersion = JavaLanguageVersion.of(25)` on the build machine. If not, Phase 1 must document as blocker (per §3).
- A3: `org.springframework.ai:spring-ai-starter-store-redis` resolvable under 2.0.0-SNAPSHOT BOM. If absent, Phase 6 will be blocked pending confirmation.
- A4: Spring AI 2.0.0-SNAPSHOT provides MCP server/client artifacts. If absent, Phase 8 is blocked.
- A5: Package name `com.nexusai.platform` is acceptable to user (kept for spring-ai.md compliance). The PROJECT_SPEC §4.1 example `com.example.springai` is treated as an illustrative example, not a hard requirement, because spring-ai.md ("always applied workspace rules") explicitly names `com.nexusai.platform.controller`. If user disagrees, this is OQ-1.
- A6 (updated): Gradle is retained (no Maven migration). The PROJECT_SPEC §2 statement "Maven" is treated as the illustrative default and overridden by explicit user directive.

## Open Questions
- [ ] **OQ-1 Package root**: Confirm `com.nexusai.platform` is kept (per spring-ai.md) vs. migrating to `com.example.springai` (per PROJECT_SPEC §4.1 illustration). Default: keep `com.nexusai.platform` per "always applied" spring-ai.md.
- [x] **OQ-2 Build tool**: **RESOLVED 2026-09-14 by user directive**: Keep Gradle; no Maven migration.
- [x] **OQ-2.1 Descriptive name**: **RESOLVED 2026-09-14 by user directive**: Rename to `nexus-ai-platform`.
- [ ] **OQ-3 Packaging**: JAR (default for Spring Boot) vs WAR (per Single Window user rules, which appear to be for a different project). Default: executable JAR, because this is a standalone reference app, not the sw-* Single Window microservices.
- [ ] **OQ-4 Initial provider**: Confirm Google Gemini as sole initial provider (per spring-ai.md). Default: yes, with stubs for future OpenAI/Azure/Anthropic/Ollama property namespaces.
- [ ] **OQ-5 Java 25 availability**: If Java 25 EA cannot be installed, should we document + block, or downgrade with explicit written rationale? Default per §3: block and document.

## Acceptance Criteria

### AC-1: Phase 1 Project Skeleton compiles and tests pass
- **Type**: `rule`
- **Given**: Repository with updated `build.gradle` + `settings.gradle` (renamed to `nexus-ai-platform`), modular package structure created, `application.yml` profiles in place, and placeholder `@Configuration` / `@ConfigurationProperties` classes.
- **When**: `./gradlew clean test` is executed from repository root with `JAVA_HOME=Java25` (or Gradle toolchain auto-provisioning) and the Spring snapshot repository reachable.
- **Then**: Build succeeds; tests pass (at minimum Spring context loads without beans-missing exceptions for conditional-on-property beans); no compiler errors.
- **Pass Condition**: Exit code 0 from `./gradlew clean test`.
- **Evidence**: Capture of `./gradlew clean test --console=plain` console output committed to Phase 1 task Completion Evidence.

### AC-2: No hardcoded secrets in versioned files
- **Type**: `rule`
- **Given**: The HEAD of the implementation branch.
- **When**: `git grep -nE '(gsk_|sk-|api[_-]?key|secret|password)\s*[:=]\s*["\x27]?[A-Za-z0-9_-]{8,}'` runs over `*.properties,*.yml,*.yaml,*.java,*.gradle,*.kts` excluding `build/`, `.gradle/`, `.git/`, and `${ENV_VAR}` env-var interpolations only.
- **Then**: Zero matches. `application*.yml` references `${…}` env vars only.
- **Pass Condition**: Zero literal secret matches.
- **Evidence**: Output of the grep command showing 0 matches.

### AC-3: Modular package structure matches §4.1 (adapted to com.nexusai.platform)
- **Type**: `rule`
- **Given**: `src/main/java/com/agent/sample/` directory.
- **When**: The directory listing is produced.
- **Then**: The directories `config, security, common, exception, controller, dto, model, chat, memory, prompt, rag, embedding, vectorstore, tools, mcp, multimodal, structured, sql, observability, admin` exist (empty is acceptable in Phase 1; structure must be in place).
- **Pass Condition**: All 20 directories present.
- **Evidence**: Directory listing output.

### AC-4: Configuration Properties + multi-profile YAML in place
- **Type**: `rule`
- **Given**: `src/main/resources/`.
- **When**: Inspecting files and `@ConfigurationProperties` beans.
- **Then**: `application.yml`, `application-local.yml`, `application-docker.yml`, `application-test.yml` exist. Properties classes exist for `AiProperties` (model, api-key, timeouts), `MemoryProperties` (max-messages, ttl), `RagProperties` (chunking chunk-size/overlap), `McpProperties` (servers list), `JwtProperties`, `RateLimitProperties`; all fields bound via env-var placeholders, no hardcoded values for secrets.
- **Pass Condition**: Files present; `./gradlew processTestResources` validates YAML syntax; `@ConfigurationPropertiesScan` succeeds in contextLoads test.
- **Evidence**: Test log confirming properties bound; file listing.

### AC-5: ADR skeleton and C4 architecture diagrams present
- **Type**: `rule`
- **Given**: `docs/` directory.
- **When**: Listing `docs/adr`, `docs/architecture`, and checking C4 Mermaid.
- **Then**: `docs/adr/ADR-001.md` through `ADR-010.md` created with headers and Context placeholders (statuses PROPOSED in Phase 1; at minimum ADR-001 through ADR-005 fully written including ADR note on Gradle-vs-Maven decision). `docs/architecture/architecture-overview.md` contains C4 Context + Container Mermaid diagrams (Mermaid fenced blocks).
- **Pass Condition**: All 10 ADR stubs exist with required sections; architecture-overview.md includes both diagrams.
- **Evidence**: File listing; rendered Mermaid inspection.

### AC-6: Gradle build retained and project renamed to descriptive identity
- **Type**: `rule`
- **Given**: Repository root.
- **When**: Listing root files and reading `settings.gradle`, `build.gradle`, `application.yml`.
- **Then**:
  1. `build.gradle` and `settings.gradle` exist; no `pom.xml` at root.
  2. `settings.gradle` contains `rootProject.name = 'nexus-ai-platform'`.
  3. `build.gradle` declares `group = 'com.nexusai'` and sets `base { archivesName = 'nexus-ai-platform' }` (or equivalent mechanism for JAR base name).
  4. `spring.application.name` in active YAML/properties equals `nexus-ai-platform`.
- **Pass Condition**: All four sub-conditions satisfied.
- **Evidence**: Grep of the three files showing the new name.

### AC-7: Dependency compatibility verified and documented
- **Type**: `rubric`
- **Dimension**: Faithfulness of compatibility review per §3 (Critical Compatibility Requirement).
- **Scale**: 0-2
- **Anchors**: 0 = no checks run, 1 = `./gradlew dependencies` run but not every API verified, 2 = `./gradlew dependencies` + `./gradlew compileJava compileTestJava` run, and every Spring AI API surface planned for Phase 2–Phase 12 explicitly verified to exist in resolved Javadocs/sources (via jar scan or IDE); any mismatch recorded in `docs/architecture/compatibility-report.md`.
- **Pass Threshold**: >= 2
- **Evidence**: `./gradlew dependencies` output; `./gradlew compileJava compileTestJava` exit code 0; compatibility-report.md with API verification checklist.

### AC-8: Architecture quality of modular layout
- **Type**: `rubric`
- **Dimension**: Adherence to layered architecture (§5) and module boundaries.
- **Scale**: 1-5
- **Anchors**: 1 = giant package with all classes; 3 = packages exist but cross-imports leak; 5 = strict单向imports: controller→(chat|rag|...) service packages→infrastructure; controllers never import repository or Spring AI impl classes; no circular module references.
- **Pass Threshold**: >= 4
- **Evidence**: jdeps-like import scan or manual audit of import statements across packages.
