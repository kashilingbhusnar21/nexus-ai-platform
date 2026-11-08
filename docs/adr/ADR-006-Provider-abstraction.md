# ADR-006 Provider abstraction

## Status

PROPOSED

## Context

The platform must support multiple LLM and embedding providers (OpenAI, Azure OpenAI, Google Gemini, Anthropic, Ollama, OpenAI-compatible) without leaking provider-specific code into application, domain, or controller layers. Provider SDKs, configuration classes, and option objects differ substantially across vendors; a provider-neutral port is required so that a model selection can be switched at runtime via configuration and per-request model selection (e.g., `model` field on `ChatRequest`) works uniformly. Additionally, health checks, observability tags, and error mapping must be normalised across providers so dashboards and alerts do not depend on the currently active backend.

## Decision

Introduce a small provider-abstraction layer within `config/` and `common/` that (a) exposes a provider-neutral `ModelProvider` enum and typed `ChatOptions` / `EmbeddingOptions` builders owned by the application, (b) translates application options into the equivalent Spring AI provider options at the infrastructure boundary, (c) centralises the conditional bean wiring for each provider behind `@ConditionalOnProperty` and profiles, and (d) maps provider-specific exceptions (HTTP 429, 5xx, timeouts, auth failures) into a single application exception hierarchy. No application-layer code may reference `OpenAiChatModel`, `GeminiChatModel`, `AnthropicChatModel`, or any other provider concrete class directly. Default and per-request model selection is performed by a single `ModelRouter` that consults configuration and request context.

## Alternatives

TBD in later phases

## Trade-offs

TBD in later phases

## Consequences

- Provider auto-configuration classes are isolated and independently testable.
- The application surfaces a consistent `model` identifier space (`gpt-4o`, `gemini-1.5-pro`, `claude-sonnet-4`, `ollama:llama3`, etc.) regardless of which backend is active.
- Missing provider features (e.g., structured output on one model, image input on another) can be explicitly rejected with a stable error code before reaching the LLM call.
