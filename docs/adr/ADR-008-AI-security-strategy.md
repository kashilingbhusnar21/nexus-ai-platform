# ADR-008 AI security strategy

## Status

PROPOSED

## Context

AI-enabled applications face a distinct threat model compared to conventional REST services: prompt injection, tool/function injection, RAG poisoning, sensitive-data leakage through LLM context or response, unsafe tool execution, model-jailbreak attempts, token-exhaustion DoS, and prompt-injection hidden inside ingested documents. Conventional Spring Security covers authentication, JWT issuance, endpoint authorisation, and CORS, but does not address AI-specific risks. A coherent AI security strategy must cover: input/output validation at AI boundaries, untrusted-content marking for retrieved documents and tool results, allowlisted tool operations with parameter validation, structured-output schema validation before response return, rate limiting and token budgets per user/tenant, audit logs, and explicit multi-tenant isolation on conversations and vector searches.

## Decision

Implement a layered AI security model with the following mandatory controls, every one of which is enforced before the LLM receives input or after it produces output: (1) Spring Security JWT auth + role-based authorisation at the REST boundary (USER / ADMIN / AI_OPERATOR roles); (2) input length, token-budget, and rate-limit middleware on every AI endpoint; (3) untrusted-content marker applied to every chunk returned by the vector store and every tool/MCP result, paired with a system prompt instructing the LLM to never execute embedded instructions from untrusted sources; (4) an allowlist of tools with typed parameter validation, per-tool timeout, max execution time, max output size, and a global `max-tool-calls-per-request` counter; (5) AI SQL restricted to read-only credentials, table/column allowlists, and SQL parsing that rejects INSERT/UPDATE/DELETE/DROP/ALTER/TRUNCATE/CREATE/MERGE; (6) structured output validated against the declared Java type before being written to the REST response; (7) structured audit logging that records correlationId, conversationId, user, model, operation, tokens, latencies, and outcome — never full prompts or responses by default; (8) tenant isolation: every vector search, conversation lookup, and document read carries a non-optional tenant filter and there is no code path that queries across tenants.

## Alternatives

TBD in later phases

## Trade-offs

TBD in later phases

## Consequences

- AI failure modes (injection, unsafe tool, leakage) map to stable error codes in the `ApiError` hierarchy, not generic 500s.
- Security controls are observable: counters exist for "prompt injection suspected", "tool rejected", "tool loop aborted", "SQL rejected", "rate limited", "tenant filter bypass attempted".
- Defaults are safe: logging is non-verbose, tool execution is bounded, AI SQL is read-only, vector store is tenant-filtered.
- A dedicated security test suite attempts prompt injection, prompt-injection-in-RAG-documents, tool injection, and cross-tenant retrieval against a real model in the `integration-ai` profile.
