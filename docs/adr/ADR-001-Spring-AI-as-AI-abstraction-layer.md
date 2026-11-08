# ADR-001 Spring AI as AI abstraction layer

## Status

PROPOSED

## Context

The reference platform must integrate with multiple LLM providers (OpenAI, Azure OpenAI, Google Gemini, Anthropic, Ollama, and OpenAI-compatible models) while supporting a broad feature matrix: chat, streaming, embeddings, vector stores, tool calling, MCP, structured output, multimodal input, RAG, and AI SQL. Directly coding against each provider SDK would introduce tight coupling, duplicated abstraction logic, inconsistent error handling, and a high maintenance burden when swapping or adding providers. The team needs a single, idiomatic Spring-native abstraction that normalizes these capabilities behind a consistent API surface aligned with Spring Boot conventions (auto-configuration, property binding, Web integration, Observability).

## Decision

Adopt Spring AI as the exclusive AI abstraction layer for the entire platform. All AI capabilities (chat, streaming, embeddings, vector stores, tool calling, MCP, structured output, multimodal, RAG orchestration) will be consumed through Spring AI's public APIs and auto-configured beans. Provider-specific code is restricted to configuration-time adapter selection (properties, profiles) and must not leak into domain, application, or controller layers. The platform will depend on Spring AI BOM (`spring-ai-bom`) aligned to the configured Spring Boot BOM version.

## Alternatives

1. **Direct SDK integration per provider** — call OpenAI Java SDK, Google AI Java SDK, Anthropic SDK, Ollama HTTP client directly with an in-house wrapper.
2. **LangChain4j** — use the LangChain4j library as the abstraction layer, optionally with its Spring Boot starter.
3. **Semantic Kernel for Java** — use Microsoft's Semantic Kernel Java bindings as the abstraction.
4. **Bare HTTP clients (RestClient/WebClient)** — hand-roll JSON request/response mapping for each provider REST API without a dedicated AI library.

## Trade-offs

- **Spring AI vs. direct SDKs**: Spring AI trades some depth of provider-specific tuning for uniformity and Spring integration. Advanced provider knobs (e.g., OpenAI structured output schema variants, Gemini function-calling modes) are only available where Spring AI exposes them; the team may need to contribute or wrap custom `ChatOptions`/`ModelOptions` to reach advanced APIs.
- **Spring AI vs. LangChain4j**: Spring AI ships within the Spring ecosystem, is co-designed with Spring Boot auto-config, property binding, and Actuator/Micrometer, and has a smaller dependency footprint than LangChain4j's chaining-oriented API. LangChain4j offers richer agent/tool DSL, more pre-built RAG primitives, and broader community recipes; Spring AI keeps architecture closer to standard Spring idioms (Services, Templates, Callbacks).
- **Spring AI vs. Semantic Kernel**: Semantic Kernel has first-class Java support but prioritizes .NET and Python, and its Spring integration is a bolt-on. Spring AI's lifecycle, release cadence, and BOM are managed alongside Spring Boot, reducing version-drift risk.
- **Spring AI vs. hand-rolled HTTP**: Hand-rolling guarantees zero abstraction overhead and full control, but requires the team to implement (and test) streaming SSE handling, structured output converters, function/tool marshaling, embedding batching, vector-store adapters, retry/circuit-breaker integration, and observability hooks — a multi-month effort that is not the platform's differentiator.

## Consequences

- **Positive**: Consistent API across providers enables hot-swappable backends via properties/profiles; auto-configuration reduces boilerplate for chat models, embedding models, and vector stores; natural integration with Spring Security, Actuator/Micrometer, Validation, and WebFlux/SSE streaming; reduced surface for security mistakes (tool input validation, prompt templating).
- **Negative**: The team is coupled to Spring AI's release cadence and API stability; snapshot/pre-1.0 APIs (ChatClient, MCP, RedisVectorStore) may have breaking changes between milestones; some provider features require waiting for Spring AI support or writing thin provider-specific `ChatOptions` extensions; bugs in Spring AI itself block platform features and need upstream workarounds or patches.
- **Mitigations**: Pin Spring AI version explicitly and track release notes; wrap Spring AI types behind internal application services (not leak to REST DTOs); maintain provider compatibility test suite per profile; keep a thin adapter layer for every Spring AI class used so that if Spring AI must be replaced, the blast radius is bounded.
