# Compatibility Report

This report captures the current compatibility analysis and Spring AI API inventory status for the Nexus AI Platform. Status markers are placeholders (`EXISTS` / `PARTIAL` / `ABSENT`) to be populated by automated compilation checks and integration tests once the full dependency set is pinned.

## Java 25 status

Status marker: **PARTIAL**

- Project targets `sourceCompatibility = 25` and `targetCompatibility = 25` in the Gradle build; runtime JDK requirement is explicitly Java 25.
- Spring Boot 4.1.x baseline declares Java 25 as a supported LTS target.
- Language features (records, pattern matching for switch, string templates where preview/incubator, unnamed classes & instance main, stream gatherers) may be used where safe for production; preview features require `--enable-preview` in both compile and test JVM args.
- Open JDK 25 compatibility with Gradle wrapper, Testcontainers, JUnit 5, Mockito, and Lombok must be re-verified at the start of each Phase to avoid toolchain regressions.
- Note: Java 25 is the current bleeding-edge release; any third-party dependency that declares a hard max on Java `< 25` must be flagged, pinned, or replaced with a compatible fork before Phase 2 completes.

## Spring Boot 4.1.0 status

Status marker: **PARTIAL**

- Project consumes the **stable Spring Boot `4.1.0`** release for dependency management; Actuator, Web, Security, Validation, Data, and Test starters inherit their managed versions from this release. The plugin was moved off `4.1.0-SNAPSHOT` to `4.1.0` for reproducible builds.
- Reproducibility: the release is immutable, so transitive versions (Micrometer, Reactor, Jackson, Tomcat/Jetty) are pinned by the Boot BOM rather than drifting with snapshot publications. (Spring AI remains on `2.0.0-SNAPSHOT`; see the section below.)
- Spring Framework 7.x (transitive via Boot 4.1) and Jakarta EE 11 namespace (`jakarta.*`) are required; any dependency still on the `javax.*` namespace is incompatible and must be excluded or upgraded.
- Actuator endpoint exposure, Observability auto-config, RestClient/WebClient auto-config, and AOT processing options are assumed stable in 4.1.x; any breaking change in a milestone must be captured here and the affected module reworked.
- Property binding migration (`@ConfigurationProperties` prefix rules, relaxed-binding behaviour) must be verified against Spring Boot 4.1 release notes and a dedicated `@ConfigurationProperties` test added to the Phase 2 test suite.

## Spring AI 2.0.0-SNAPSHOT BOM status

Status marker: **PARTIAL**

- Project depends on `spring-ai-bom:2.0.0-SNAPSHOT` imported via Gradle platform/BOM alignment; all Spring AI modules (core, openai, gemini, anthropic, ollama, azure openai, redis store, mcp, etc.) derive versions from this BOM.
- Spring AI 2.0.0 line is closely tied to Spring Boot 4.1 and Spring Framework 7.x; downgrading either breaks transitive compatibility.
- APIs under active evolution in 2.0 snapshots: `ChatClient` fluent API surface, structured output converters, `RedisVectorStore` indexing strategy, MCP transport bindings, and auto-configuration property names. Breaking changes in the snapshot must be recorded here the moment they cause build or test failures; "compiles against last week's snapshot" is not a durable compatibility claim.
- Each provider starter (OpenAI, Gemini, Anthropic, Ollama, Azure OpenAI) must individually compile and pass a smoke test (instantiation + no-op call) under an optional `integration-ai` profile; the default build must not depend on live provider availability.
- The `spring-ai-*-spring-boot-starter` auto-configuration contracts (property prefixes, conditional beans, health indicators) must be checked against the Spring AI reference docs; any reliance on undocumented auto-config internals is flagged as tech debt.

## API inventory table

| # | Spring AI API | Target module | Purpose / expected contract | Status |
|---|---------------|---------------|-----------------------------|--------|
| 1 | `ChatClient.Builder` | chat, rag, structured, tools, mcp, sql, multimodal | Fluent builder for constructing `ChatClient` instances; binds `ChatModel`, default options, advisors, tool callbacks, chat memory, prompt template variables. | EXISTS |
| 2 | `ChatClient.prompt()` | chat, rag, structured, tools, mcp, sql, multimodal | Entry point for building a prompt request; accepts `Prompt`, `String`, or `UserMessage`; chains `system()`, `user()`, `advisors()`, `tools()`, `memory()`, `options()`. | EXISTS |
| 3 | `ChatClient.call()` | chat, rag, structured, tools, mcp, sql | Blocking terminal operation: returns `ChatResponse`, typed entity via structured output converter, or plain `String` content. Used for non-streaming REST endpoints. | EXISTS |
| 4 | `ChatClient.stream()` | chat, rag, multimodal | Streaming terminal operation: returns `Flux<ChatResponse>` / `Flux<String>` chunked content via reactive pipelines; feeds SSE streaming endpoints with per-token delivery. | EXISTS |
| 5 | `ChatMemory` | memory, chat, rag | Spring AI memory SPI: `add()`, `get()`, `clear()` message stores with conversation key; default implementations include in-memory, Redis-backed, and MessageWindow advisors. | PARTIAL |
| 6 | `RedisVectorStore` | vectorstore, rag, embedding | Redis Stack-backed `VectorStore` implementation using RediSearch HNSW/FLAT indexes and RedisJSON; supports `similaritySearch()` with metadata filters and `add()`/`delete()` for document chunks. | PARTIAL |
| 7 | `StructuredOutput` (or `BeanOutputConverter`) | structured, sql | Converts LLM text/JSON response into a strongly-typed Java object (`Person`, classification result, summary DTO, SQL result wrapper); driven by Bean schema or JSON schema option. | PARTIAL |
| 8 | `ToolCallback` / `@Tool` | tools, mcp | Registers plain Java methods as LLM-callable functions; `@Tool` on method + parameter descriptions; `ToolCallback` adapter wraps Spring beans or MCP tools into the unified function-calling SPI. | PARTIAL |
| 9 | `McpServer` | mcp | Spring AI MCP server adapter exposing Tools, Resources, and Prompts over MCP transport; handles discovery, invocation lifecycle, and protocol framing for external MCP clients. | PARTIAL |
| 10 | `McpClient` | mcp | Spring AI MCP client adapter connecting to configurable remote MCP servers; performs capability discovery, tool invocation, resource fetch, and prompt template loading; merges remote tools into the LLM tool catalog. | PARTIAL |
| 11 | `Multimodal` (image prompt via `ChatClient`) | multimodal | Enriches prompt with `Media` / image MIME part (URL, byte array, base64) alongside text; binds to multimodal-capable models via provider-specific ChatOptions; returns text or structured analysis result. | PARTIAL |
| 12 | `EmbeddingModel` | embedding, vectorstore, rag | Embedding SPI producing `float[]` / `Embedding` vectors from text input; provider adapters (text-embedding-*, Gemini embeddings, Voyage, etc.) via Spring AI starters; supports batching and dimension configuration. | EXISTS |
