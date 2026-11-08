# ADR-007 Chat memory strategy

## Status

PROPOSED

## Context

Chat and Conversational RAG require persisting message history keyed by `conversationId`, with bounded size, TTL-based expiration, retrieval by both the LLM prompt and the management REST API, and the ability to delete conversations explicitly. Unbounded history risks prompt-token blow-up, PII leakage, and memory exhaustion in the backing store. The platform already runs Redis Stack, which offers TTL natively and can serve both the vector store and the memory store with a single operational dependency. Chat-memory requirements span: simple last-N message windows, token-aware summarising memories, per-conversation metadata (model used, created/updated timestamps, owner/tenant), and observability (active conversation count, eviction rate, hit/miss on lookups).

## Decision

Implement `ConversationMemoryService` on top of Redis with a pluggable memory strategy interface. The default strategy is a last-N message window (`ai.memory.max-messages`, default 20) combined with a per-conversation TTL (`ai.memory.ttl`, default 3600 seconds). Memory entries are keyed by `conversationId` and sharded by optional `tenantId`. A second strategy — summarising memory that compresses older turns into a summary prompt when the window overflows — is designed as the next plug-in and requires no controller/DTO changes. All memory writes go through the service so size/TTL invariants are enforced, and reads are decorated with a structured observability counter. REST APIs for conversation listing, retrieval, and deletion operate exclusively on this service; LLM prompt assembly consumes the service through a domain port so the memory source is swappable.

## Alternatives

TBD in later phases

## Trade-offs

TBD in later phases

## Consequences

- Redis capacity is sized for both vector indexes and conversation history; TTL prevents silent growth.
- Prompt context stays bounded even for long-lived conversations.
- Conversation listings and deletion are Redis-native operations with predictable latency.
- A future swap to an SQL-backed conversation archive (for compliance / long retention) is isolated to the strategy implementation.
