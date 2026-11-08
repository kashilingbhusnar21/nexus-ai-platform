# ADR-009 AI observability strategy

## Status

PROPOSED

## Context

AI operations have unique observability demands: not just HTTP request latency and error rate, but token usage (prompt, completion, cached, total), LLM latency split from vector-search latency and tool-execution latency, per-model cost attribution, retrieval quality signals (top-K scores, chunk count, reranker deltas), streaming throughput, MCP tool-call rates, AI-specific error categories (429 rate limit, auth failure, timeout, content filter), and correlation IDs that tie a single REST request through every pipeline stage and across retries. Spring Boot Actuator and Micrometer (metrics, tracing) must be configured so all of these signals are exported consistently and can be correlated back to structured application logs.

## Decision

Adopt Micrometer + Micrometer Tracing as the sole metrics and tracing surface, with Spring Boot Actuator exposing health, info, metrics, and Prometheus scrape endpoints. Every AI pipeline stage records a Micrometer timer with stable name conventions: `ai.chat.requests`, `ai.chat.latency`, `ai.llm.latency`, `ai.llm.errors`, `ai.llm.tokens.prompt`, `ai.llm.tokens.completion`, `ai.llm.tokens.total`, `ai.rag.requests`, `ai.rag.retrieval.latency`, `ai.rag.chunks.retrieved`, `ai.embedding.latency`, `ai.vectorstore.search.latency`, `ai.tool.calls`, `ai.tool.errors`, `ai.tool.latency`, `ai.mcp.calls`, `ai.mcp.errors`, `ai.mcp.latency`, `ai.rate.limited`. Structured application logs include `correlationId`, `requestId`, `conversationId`, `operation`, `model`, `latencyMs`, `tokenUsage`, and `status`, with `correlationId` propagated into the Micrometer trace and MDC so logs, metrics, and traces align by ID. Actuator health indicators cover LLM connectivity, Redis/vector store reachability, and MCP server reachability, each exposed as a separate Health component so dashboards can isolate failures. Full prompt/response payload logging is disabled by default and gated behind an explicit `ai.logging.verbose=true` flag that is never true in production profiles.

## Alternatives

TBD in later phases

## Trade-offs

TBD in later phases

## Consequences

- Dashboards (Grafana/Prometheus) can render AI-specific panels: per-model latency heatmaps, token cost per endpoint/tenant, tool-call error rate, retrieval latency p95, streaming chunk inter-arrival time.
- Tracing shows the full fan-out of a Conversational RAG request: memory lookup → query rewrite → embedding → vector search → metadata filter → rerank → context assembly → LLM call → (optionally) tool call → final LLM call → response.
- SLOs can be defined in terms of AI-specific percentiles, not just HTTP p95: e.g., "95 % of RAG queries retrieve top-K in < 300 ms, complete end-to-end in < 3 s, and stay under a 429 rate-limit error budget of 0.1 %".
- Debugging a production failure has a single canonical path: pick a correlation ID from structured logs → find the trace → inspect per-span tags (model, tokens, scores, tool name) → correlate with metrics counter jumps around the same window.
