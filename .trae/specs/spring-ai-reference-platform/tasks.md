# Nexus AI Platform - Implementation Plan (Phase 1 — Architecture only)

Per PROJECT_SPEC §54 and §60 ("First Action"), the queue below contains **Phase 1 tasks only**. Phases 2–13 are intentionally out of scope until user approval.

**User directives applied (2026-09-14)**:
1. Retain Gradle; no Maven migration.
2. Rename project/app to `nexus-ai-platform`.

---

## Task 1: Harden Gradle build — rename project identity + add Phase 1 starters
- **Status**: `pending`
- **Priority**: high
- **Depends On**: None
- **Description**:
  - **Rename identity (G6 / AC-6)**:
    - `settings.gradle`: set `rootProject.name = 'nexus-ai-platform'`.
    - `build.gradle`: set `group = 'com.nexusai'`, `version = '0.1.0-SNAPSHOT'`; apply `base` plugin and configure `base { archivesName = 'nexus-ai-platform' }` (or Gradle 9+ equivalent).
    - Remove existing `application.properties`; replace with `application.yml` (Task 3) that sets `spring.application.name: nexus-ai-platform`.
  - **Add starters / dependencies for all Phase 1–Phase 12 planned modules (managed by Spring AI BOM)**:
    - Existing: `spring-boot-starter-webflux`, `spring-boot-starter-actuator`, `lombok`, `spring-ai-starter-model-google-genai`, devtools.
    - Add:
      - `spring-boot-starter-validation`
      - `spring-boot-starter-security`
      - `spring-boot-starter-data-redis-reactive` (Reactive Redis to match WebFlux)
      - `spring-boot-starter-oauth2-resource-server`
      - `org.springframework.ai:spring-ai-starter-store-redis`
      - `org.springframework.boot:spring-boot-starter-cache`
      - `io.micrometer:micrometer-tracing-bridge-brave`
      - `io.github.resilience4j:resilience4j-spring-boot3` (or Boot 4 equivalent; circuit breaker / retry / rate limiter foundation)
      - `org.springdoc:springdoc-openapi-starter-webflux-ui` (pin version compatible with Boot 4 if available; else document gap)
      - `org.springframework.boot:spring-boot-starter-json` (if not already pulled in)
    - **Test scope**: `spring-boot-starter-test`, `reactor-test`, `org.springframework.security:spring-security-test`, `io.projectreactor:reactor-test`, `junit-platform-launcher`, Testcontainers BOM imported via Gradle `testImplementation` platform: `org.testcontainers:testcontainers-bom:1.20.+"` (or latest compatible), plus `org.testcontainers:junit-jupiter`, `org.testcontainers:redis`.
  - **Gradle plugins / configuration**:
    - Keep `java` + Spring Boot plugin + dependency management plugin.
    - Keep Java 25 toolchain; add `jvmToolchain { languageVersion = JavaLanguageVersion.of(25) }` (already present).
    - Configure `test` task: `useJUnitPlatform()`.
    - Add Lombok annotation processor paths for compileJava, compileTestJava; ensure Gradle 9.x passes `-parameters` to javac for Spring parameter discovery.
    - Keep `mavenCentral()` + `maven { url = 'https://repo.spring.io/snapshot' }` repositories.
  - **Do NOT**: add a pom.xml; delete any pom.xml if present.
- **Acceptance Criteria Addressed**: AC-1, AC-6, AC-7
- **Test Requirements**:
  - `rule` TR-1.1: `./gradlew -q dependencies --configuration runtimeClasspath` exits 0 and shows: spring-boot-starter-webflux, starter-validation, starter-security, starter-data-redis-reactive, starter-oauth2-resource-server, spring-ai-starter-model-google-genai, spring-ai-starter-store-redis, micrometer-tracing-bridge-brave, resilience4j (if available), springdoc, testcontainers. Evidence: captured output.
  - `rule` TR-1.2: Root contains `build.gradle`, `settings.gradle`, no `pom.xml`. `settings.gradle` matches `rootProject.name = 'nexus-ai-platform'`; `build.gradle` has archivesName/group/version set. Evidence: grep output + `ls`.
  - `rule` TR-1.3: `./gradlew -q compileJava compileTestJava` exits 0 against existing Java sources (adjust imports as needed — e.g. remove non-existent `org.springframework.ai.chat.client.ResponseEntity` import in ChatController and replace with `org.springframework.http.ResponseEntity`). Evidence: exit code 0.
- **Notes**: If Spring Boot 4.1.0-SNAPSHOT, Spring AI 2.0.0-SNAPSHOT, or a declared starter cannot resolve, stop and record blocker per §3; do not downgrade. If resilience4j for Boot 4 does not exist, omit the dependency but add a TODO note in build.gradle + compatibility report.

---

## Task 2: Create modular package structure under `com.nexusai.platform`
- **Status**: `pending`
- **Priority**: high
- **Depends On**: Task 1 (ordering; structurally independent)
- **Description**:
  - Create the following package directories with `package-info.java` placeholders so directories survive Git checkout:
    - `src/main/java/com/agent/sample/config/` (move WebclientConfig into here only if it fits; otherwise keep in place for now)
    - `src/main/java/com/agent/sample/security/`
    - `src/main/java/com/agent/sample/common/`
    - `src/main/java/com/agent/sample/exception/`
    - `src/main/java/com/agent/sample/controller/` (keep existing ChatController/StreamingController here for Phase 1; they will be reorganized in Phase 3)
    - `src/main/java/com/agent/sample/dto/` (keep existing Post/Employee here)
    - `src/main/java/com/agent/sample/model/`
    - `src/main/java/com/agent/sample/chat/`
    - `src/main/java/com/agent/sample/memory/`
    - `src/main/java/com/agent/sample/prompt/`
    - `src/main/java/com/agent/sample/rag/`
    - `src/main/java/com/agent/sample/embedding/`
    - `src/main/java/com/agent/sample/vectorstore/`
    - `src/main/java/com/agent/sample/tools/`
    - `src/main/java/com/agent/sample/mcp/`
    - `src/main/java/com/agent/sample/multimodal/`
    - `src/main/java/com/agent/sample/structured/`
    - `src/main/java/com/agent/sample/sql/`
    - `src/main/java/com/agent/sample/observability/`
    - `src/main/java/com/agent/sample/admin/`
    - Also keep `com.nexusai.platform.service/` containing existing GeminiService/PostService during Phase 1; it will be refactored into per-feature packages in Phase 3/5/6.
  - In parallel, create equivalent test packages under `src/test/java/com/agent/sample/…`.
- **Acceptance Criteria Addressed**: AC-3, NFR-1, NFR-11
- **Test Requirements**:
  - `rule` TR-2.1: All 20 packages exist under `src/main/java/com/agent/sample/`. Evidence: `find src/main/java/com/agent/sample -maxdepth 1 -type d | sort` output.
  - `rubric` TR-2.2: Directory hygiene; scale 1-5; 1=packages missing, 3=half present, 5=all 20 present with `package-info.java` marker placeholders preventing empty-dir loss in Git; threshold >=4. Evidence: listing + presence of marker files.

---

## Task 3: Introduce Configuration Properties + multi-profile YAML + remove hardcoded API key
- **Status**: `pending`
- **Priority**: high
- **Depends On**: Task 2 (needs config package; can run in parallel after Task 1 rename complete)
- **Description**:
  - Delete `src/main/resources/application.properties`.
  - Create 4 YAML profiles under `src/main/resources/`:
    - **`application.yml`** (defaults + placeholders):
      ```yaml
      spring:
        application:
          name: nexus-ai-platform
        profiles:
          active: ${SPRING_PROFILES_ACTIVE:local}
        ai:
          google:
            genai:
              api-key: ${SPRING_AI_GOOGLE_GENAI_API_KEY:}
              chat:
                options:
                  model: ${SPRING_AI_GOOGLE_GENAI_CHAT_MODEL:gemini-2.5-flash}
                  temperature: ${SPRING_AI_GOOGLE_GENAI_CHAT_TEMPERATURE:0.7}
        data:
          redis:
            host: ${REDIS_HOST:localhost}
            port: ${REDIS_PORT:6379}
            password: ${REDIS_PASSWORD:}
      management:
        endpoints:
          web:
            exposure:
              include: health,info,metrics,env,loggers,prometheus
        endpoint:
          health:
            show-details: when_authorized
            show-components: always
      logging:
        level:
          com.nexusai.platform: INFO
          org.springframework.ai: WARN
      ```
    - **`application-local.yml`**: Detailed actuator health, AI logging DEBUG, Redis localhost, sample rate limits.
    - **`application-docker.yml`**: Redis hostname `redis`, server port 8080, production logging levels (WARN+ for org), actuator restricted.
    - **`application-test.yml`**: Spring context with `spring.main.allow-bean-definition-overriding=true`, JWT signing key = `test-secret-change-me-in-prod`, Redis Testcontainers autostart property, logging WARN.
  - Create `@ConfigurationProperties` **record** classes in `com.nexusai.platform.config` (use constructor binding, no setters):
    - `AiProperties` — prefix `ai`. Fields: provider (string), chat.model, chat.temperature, chat.maxTokens, chat.timeoutMs, chat.maxToolCallsPerRequest.
    - `MemoryProperties` — prefix `ai.memory`. Fields: maxMessages(int)=20, ttlSeconds(long)=3600.
    - `RagProperties` — prefix `rag`. Nested record `Chunking` with chunkSize(int)=1000, overlap(int)=200; topKDefault(int)=5.
    - `McpProperties` — prefix `mcp`. Field: `List<Server> servers` where `Server` is nested record `{name, url, timeoutMs}`.
    - `JwtProperties` — prefix `jwt`. Fields: issuer, audience, secret, expireSeconds.
    - `RateLimitProperties` — prefix `rate-limit`. Nested per-endpoint: `chat.requestsPerMinute`, `rag.requestsPerMinute`, `embeddings.requestsPerMinute`, defaults.
  - Add to `NexusAiApplication`: `@ConfigurationPropertiesScan("com.nexusai.platform.config")` + `@EnableCaching` (Phase 1 enable cache, Redis cache manager will be configured in Phase 2/6).
- **Acceptance Criteria Addressed**: AC-2, AC-4, NFR-3, NFR-6, NFR-11
- **Test Requirements**:
  - `rule` TR-3.1: 4 `application*.yml` files present; `application.properties` deleted. `application.yml` sets `spring.application.name=nexus-ai-platform`. Evidence: file listing + grep.
  - `rule` TR-3.2: `git grep -nE '(gsk_|sk-|api[_-]?key|secret|password)\s*[:=]\s*["\x27]?[A-Za-z0-9_-]{8,}' -- '*.properties' '*.yml' '*.yaml' '*.java' '*.gradle'` returns 0 matches (excluding `${…}` interpolations). Evidence: grep output.
  - `rule` TR-3.3: `./gradlew test --tests "*NexusAiApplicationTests*"` passes with `application-test.yml` active profile; context loads with all 6 `@ConfigurationProperties` beans bound (no BeanCreationException). Evidence: exit 0 + test log snippet.
  - `rubric` TR-3.4: Properties completeness; scale 0-2; 0=no properties classes, 1=partial (<4), 2=all 6 properties classes above exist as records with correct prefixes, nested record fields, env-var binding via @ConstructorBinding; threshold >=2. Evidence: source files present + test log.

---

## Task 4: Docs skeleton — ADRs, architecture overview, C4 diagrams, compatibility report
- **Status**: `pending`
- **Priority**: medium
- **Depends On**: Task 1 (needs resolved classpath for compatibility report)
- **Description**:
  - Create `docs/adr/` 10 ADRs (PROJECT_SPEC §49) using filenames with number prefixes (to stay glob-friendly):
    - `ADR-001-Spring-AI-as-AI-abstraction-layer.md`
    - `ADR-002-Redis-as-initial-vector-store.md`
    - `ADR-003-Modular-architecture.md` — **must include explicit Decision entry documenting "Gradle retained, Maven migration rejected per user directive 2026-09-14" as an architecture side-decision**.
    - `ADR-004-MCP-architecture.md`
    - `ADR-005-RAG-architecture.md`
    - `ADR-006-Provider-abstraction.md`
    - `ADR-007-Chat-memory-strategy.md`
    - `ADR-008-AI-security-strategy.md`
    - `ADR-009-AI-observability-strategy.md`
    - `ADR-010-AI-SQL-security-model.md`
    — Each ADR has sections: Status (PROPOSED for Phase 1), Context, Decision, Alternatives, Trade-offs, Consequences. ADR-001..ADR-005 fully written with concrete decision rationale; ADR-006..ADR-010 filled Context + Decision stubs with Alternatives/Trade-offs stubbed "TBD in Phase X".
  - Create `docs/architecture/architecture-overview.md` containing:
    - C4 **Context Diagram** (Mermaid flowchart): User → (Nexus AI Platform) → {LLM Provider, Redis Stack, MCP Servers, External Systems via Tools}.
    - C4 **Container Diagram** (Mermaid): Spring Boot WebFlux App container with sub-components (Security, Chat Module, RAG Module, Vector Store Service, Embeddings Service, Tools Registry, MCP Client, MCP Server Embedded, Observability/Tracing) → Redis → LLM Provider → External MCP Servers.
    - C4 **Component Diagram** skeleton mapping Chat/RAG/Tools/MCP modules to `com.nexusai.platform.*` packages.
  - Create `docs/architecture/compatibility-report.md` recording:
    - Java 25: status (EA/GA), Gradle toolchain provisioning success/failure, risk notes.
    - Spring Boot 4.1.0-SNAPSHOT: resolved snapshot timestamp, any API departures from Spring Boot 3.x observed in Actuator/Security/Validation auto-configs.
    - Spring AI 2.0.0-SNAPSHOT: BOM import result, list of starter GAVs resolved vs required.
    - **API inventory table** (§3 Rule 1 compliance): for each class/method planned — ChatClient.Builder, ChatClient.prompt(), .call(), .stream(), ChatMemory (if any), RedisVectorStore, StructuredOutput / BeanOutputConverter, ToolCallback / @Tool, McpServer / McpClient, Multimodal (Media/Image prompt support) — mark EXISTS / PARTIAL / ABSENT with class FQCN notes; if ABSENT record as Phase blocker.
  - Create `docs/learning/` directory with placeholder files (empty, headers only): `01-chat.md`, `02-streaming.md`, `03-memory.md`, `04-prompt-engineering.md`, `05-structured-output.md`, `06-tool-calling.md`, `07-rag.md`, `08-vector-store.md`, `09-redis.md`, `10-mcp.md`, `11-multimodal.md`, `12-observability.md`, `13-security.md`, `14-production.md`.
- **Acceptance Criteria Addressed**: AC-5, AC-7
- **Test Requirements**:
  - `rule` TR-4.1: All 10 ADR files present in `docs/adr/`; each has Status + Context + Decision + Alternatives + Trade-offs + Consequences sections. Evidence: listing + spot checks.
  - `rule` TR-4.2: `architecture-overview.md` contains ≥2 fenced `mermaid` blocks with a valid Mermaid `flowchart` start directive. Evidence: grep `'^```mermaid'` count ≥2.
  - `rubric` TR-4.3: Compatibility report thoroughness; scale 0-2; 0=missing, 1=partial inventory (≤5 APIs), 2=ALL classes in the inventory above checked with EXISTS/PARTIAL/ABSENT + FQCN notes; threshold ≥2. Evidence: report contents.

---

## Task 5: Baseline exception hierarchy + observability constants + correlation filter + root README
- **Status**: `pending`
- **Priority**: medium
- **Depends On**: Task 2, Task 3
- **Description**:
  - **Exception package (`com.nexusai.platform.exception`)**: Mirror Single Window hierarchy per user-rules Exception Handling Standards:
    - `SwBpmJsonApiException` extends `RuntimeException` — abstract base; carries `ErrorCode code` field + constructor overloads (message, message+cause, code+message, code+message+cause).
    - Subtypes (all concrete, extend base, default constructor chaining):
      - `SwResourceNotFoundException` (HTTP 404)
      - `SwValidationException` (HTTP 400)
      - `SwUnauthorizedException` (HTTP 401/403)
      - `SwExternalServiceException` (HTTP 502/503 — wraps downstream LDAP/DB2/HTTP/LLM failures)
      - `SwConflictException` (HTTP 409)
    - `ErrorCode` enum — entries (aligned with FR-24 categories):
      `INVALID_REQUEST`, `VALIDATION_ERROR`, `AUTHENTICATION_FAILURE`, `AUTHORIZATION_FAILURE`, `LLM_FAILURE`, `PROVIDER_ERROR`, `TIMEOUT`, `RATE_LIMITED`, `VECTOR_STORE_FAILURE`, `MCP_FAILURE`, `TOOL_FAILURE`, `RESOURCE_NOT_FOUND`, `CONFLICT`, `EXTERNAL_SERVICE_FAILURE`, `INTERNAL_ERROR`. Each enum value has a `defaultHttpStatus` int field.
    - `ApiError` DTO (record with lombok or explicit): `Instant timestamp`, `int status`, `ErrorCode code`, `String message`, `String path`. Constructor to populate timestamp = Instant.now().
    - Do not wire `@ControllerAdvice` yet (deferred to Phase 2 Task).
  - **Common package (`com.nexusai.platform.common`)**: `CorrelationIdWebFilter` implements `org.springframework.web.server.WebFilter` (WebFlux): generate UUID if header `X-Correlation-Id` missing; put `correlationId` into SLF4J `MDC` before chain, clear after in doFinally / try-with-resources equivalent. Not registered as `@Bean` yet — Phase 2 registers it.
  - **Observability package (`com.nexusai.platform.observability`)**: `ObservationConstants` final class with `private` constructor + `public static final String` fields:
    `AI_CHAT_REQUESTS = "ai.chat.requests"`, `AI_CHAT_LATENCY = "ai.chat.latency"`, `AI_RAG_REQUESTS = "ai.rag.requests"`, `AI_RAG_RETRIEVAL_LATENCY = "ai.rag.retrieval.latency"`, `AI_EMBEDDING_LATENCY = "ai.embedding.latency"`, `AI_TOOL_CALLS = "ai.tool.calls"`, `AI_MCP_CALLS = "ai.mcp.calls"`.
  - **Root README.md**: Per PROJECT_SPEC §58, include headers (1-19):
    1. Project overview
    2. Architecture (link to docs/architecture/)
    3. Technology stack (Java 25, Spring Boot 4.1.0-SNAPSHOT, Spring AI 2.0.0-SNAPSHOT, Gradle, WebFlux, Redis Stack, Google Gemini, Micrometer+Actuator, Resilience4j, SpringDoc, Testcontainers, Docker)
    4. Feature list (complete list from §7 matrix with Phase markers: "Phase 1 Done" / "Phase X TBD")
    5. Configuration (link to profiles + @ConfigurationProperties classes)
    6. Environment variables table: `SPRING_AI_GOOGLE_GENAI_API_KEY`, `REDIS_HOST`, `REDIS_PORT`, `SPRING_PROFILES_ACTIVE`, `JWT_SECRET`, etc.
    7. Redis setup (Docker Compose preview; link to Phase 6)
    8. LLM setup (Google Gemini key link, future provider table)
    9. MCP setup (placeholder links)
    10. Running locally (`./gradlew bootRun --args='--spring.profiles.active=local'`)
    11. Running with Docker (`docker compose up -d` preview, TBD full file in Phase 12)
    12. Running tests (`./gradlew clean test`, `./gradlew test -Pintegration-ai` profile hint)
    13. API documentation (Swagger URL `/webjars/swagger-ui/index.html`)
    14. Example requests (curl snippets with `X-Correlation-Id` header for `/api/v1/chat` TBD endpoint)
    15. Architecture diagrams (link to docs/architecture/architecture-overview.md)
    16. Security considerations (JWT, role model, prompt/tool/RAG-poisoning note, secrets policy)
    17. Production considerations (stateless, Redis cluster, rate limits, token cost, horizontal scale)
    18. Known limitations (Phase 1 scope only; Java 25 EA status; Spring snapshots; MCP/RAG/Tools pending later phases)
    19. Future enhancements (link to PROJECT_SPEC remaining phases)
- **Acceptance Criteria Addressed**: NFR-5, NFR-8, NFR-9, NFR-11
- **Test Requirements**:
  - `rule` TR-5.1: `./gradlew -q compileJava compileTestJava` succeeds with all new classes introduced above. Evidence: exit 0.
  - `rule` TR-5.2: Root README.md exists and `grep -cE '^## [0-9]+\. ' README.md` returns exactly 19 matches for the required section headers. Evidence: grep count output.
  - `rubric` TR-5.3: Exception hierarchy richness; scale 1-5; 1=classes missing, 3=partial (≤3 subtypes), 5=base + 5 subtypes present, `ErrorCode` enum defines ≥15 entries covering FR-24 categories, `ApiError` record matches the §33 envelope; threshold ≥4. Evidence: code review.

---

## Task 6: Full Phase 1 verification build + evidence capture
- **Status**: `pending`
- **Priority**: high
- **Depends On**: Task 1, Task 2, Task 3, Task 4, Task 5
- **Description**:
  - Run `./gradlew clean test --console=plain 2>&1 | tee docs/architecture/phase1-build-log.txt`; capture full output.
  - Run `./gradlew -q dependencies --configuration runtimeClasspath > docs/architecture/dependency-tree-phase1.txt`.
  - Run secret scan: `git grep -nE '(gsk_|sk-|api[_-]?key|secret|password)\s*[:=]\s*["\x27]?[A-Za-z0-9_-]{8,}' -- '*.properties' '*.yml' '*.yaml' '*.java' '*.gradle' > docs/architecture/secret-scan-phase1.txt; echo "exit=$?" >> docs/architecture/secret-scan-phase1.txt`.
  - Report Java 25 version: `./gradlew -q javaToolchains` output appended to `docs/architecture/compatibility-report.md`.
  - If any step fails, update earlier tasks until green. Do not mark Phase 1 complete, and do not start Phase 2, on a red build.
- **Acceptance Criteria Addressed**: AC-1, AC-2, AC-7
- **Test Requirements**:
  - `rule` TR-6.1: `./gradlew clean test` exits 0. `docs/architecture/phase1-build-log.txt` contains `BUILD SUCCESSFUL`. Evidence: file content.
  - `rule` TR-6.2: `dependency-tree-phase1.txt`, `secret-scan-phase1.txt`, `phase1-build-log.txt` all exist under `docs/architecture/`; secret-scan exit code appended equals 1 (git grep exit 1 = no matches). Evidence: file listing + file contents.
  - `rubric` TR-6.3: Cleanliness of build; scale 0-2; 0=test failures or errors, 1=≤5 deprecation warnings only, 2=clean build output with no "cannot find symbol" / "unknown enum constant" / "BeanCreationException" / missing Spring AI class errors; threshold ≥2. Evidence: build log tail review.
