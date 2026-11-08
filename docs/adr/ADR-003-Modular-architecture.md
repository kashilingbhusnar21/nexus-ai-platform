# ADR-003 Modular architecture

## Status

PROPOSED

## Context

The platform covers 13+ distinct AI capabilities (chat, streaming, memory, prompts, embeddings, vector store, RAG, tools, MCP, multimodal, structured output, AI SQL, observability) plus cross-cutting concerns (security, resilience, validation, error handling, rate limiting, caching). A monolithic package layout with a single `AiService` class would produce unmaintainable files, make testing impossible at the unit level, hide feature boundaries, and prevent selective enablement via Spring profiles. Concurrently, the build system decision must be recorded: the project was initialised with a Gradle wrapper (`gradlew`, `gradle/wrapper/`), while the project spec suggests Maven for Spring Boot. Build-tool consistency matters for CI, Testcontainers, Docker multi-stage builds, and developer onboarding.

## Decision

Organise the Java source tree by capability / domain package under `com.nexusai.platform.<module>`, where each module owns its own Controller (where applicable), Application Service, Domain Model, DTO, and Infrastructure adapter. Cross-cutting concerns live in `common/`, `config/`, `security/`, `exception/`, `observability/`. Do not create a god `AiService`; each capability exposes its own service interface. The top-level module structure documented in the project spec (`chat/`, `memory/`, `prompt/`, `rag/`, `embedding/`, `vectorstore/`, `tools/`, `mcp/`, `multimodal/`, `structured/`, `sql/`, `admin/`, `controller/`, `dto/`, `model/`, `config/`, `security/`, `common/`, `exception/`) is adopted. Gradle build system retained, Maven migration rejected per user directive dated 2026-09-14.

## Alternatives

1. **Layered (technical) packaging** — `controller/`, `service/`, `repository/`, `model/` at the root with every feature interleaved.
2. **Spring Boot starter per feature** — publish each capability as its own Gradle module / Maven artifact with its own auto-configuration.
3. **Hexagonal / ports-and-adapters strictly enforced** — explicit `api/`, `spi/`, `domain/`, `adapter/` sub-packages for every module.
4. **Full Maven build** — migrate `build.gradle` and wrapper to `pom.xml` using the Maven wrapper, aligning to the project spec's Maven suggestion.

## Trade-offs

- **Modular (by capability) vs. layered packaging**: Capability modules keep related code co-located, make it easy to delete/disable a feature, produce tight unit-test boundaries, and naturally align to the project's phase-based delivery. Layered packaging makes cross-feature changes easy but produces "look at the service package to find anything" sprawl.
- **Single module vs. multi-Gradle-module (starters)**: Multi-module gives the cleanest separation and publishable artifacts, but increases build configuration complexity, demands careful dependency management, and is overkill for a single reference deployment. A single Gradle module with package-level modularity is the pragmatic sweet spot for Phase 1..13.
- **Loose modular packages vs. strict hexagonal**: Strict ports-and-adapters forces discipline and easy swapping of Spring AI / vector DB / LLM providers, but introduces interface churn for features that only have one real implementation in the project lifetime. The chosen layout uses domain services that depend on abstractions (ports) exactly where external dependencies exist (LLM, Vector Store, Tool Providers, MCP Servers), without forcing `api/`/`spi/` sub-folders for every internal step.
- **Gradle vs. Maven**: Maven aligns to the Spring ecosystem default and to the project spec verbatim; Gradle has faster incremental builds, a Kotlin/Groovy DSL that is more scriptable for Docker/Testcontainers tasks, and matches the already-committed wrapper. Retaining Gradle avoids a disruptive migration that adds no feature value.

## Consequences

- **Positive**: Clear ownership boundaries map directly to Phases 3..10 of the delivery plan; feature toggling via `@ConditionalOnProperty` / profiles aligns naturally with per-module config classes; reading code for one feature requires visiting exactly one package tree; reviewers can approve modules in isolation.
- **Negative**: Shared types (e.g., `ConversationId`, `TenantId`, `DocumentId`) must live in `common/` or `model/` and be kept stable; inter-module service calls require explicit dependency documentation to avoid cycles; a single Gradle module means unused feature beans must be profile-excluded rather than module-excluded.
- **Build-system Consequences**: CI pipelines, Docker multi-stage builds, and documentation examples will use `./gradlew` not `mvnw`; the project spec's Maven guidance is superseded for this repository; any Maven-specific plugin or parent POM referenced externally must be ported to its Gradle equivalent.
- **Mitigations**: Publish a small `ArchitectureTest` (ArchUnit or equivalent) that forbids upward dependencies (e.g., `rag` may not import types from `admin`); document module dependencies in `docs/architecture/`; keep `build.gradle` dependency blocks commented by feature so Maven readers can translate the list; add a `mvn` compatibility note in `README.md`.
