# ADR-004 MCP architecture

## Status

PROPOSED

## Context

The Model Context Protocol (MCP) allows LLMs to interact with external tools, resources, and prompts through a standard wire protocol rather than ad-hoc `@Tool`-annotated Java methods. The platform must both (a) expose an MCP Server so external MCP clients (IDE plugins, other agents, third-party apps) can discover and invoke its domain capabilities — `getCustomer`, `searchCustomers`, `calculate`, `getWeather`, `searchProducts` plus `customer://{id}` / `product://{id}` / `documentation://spring-ai` resources and `customer-summary` / `product-analysis` / `technical-analysis` prompts; and (b) ship an MCP Client that can reach out to configurable external MCP servers and surface their tools to the LLM. The architecture must define how MCP tool calls are secured, timed out, rate-limited, and audited consistently with the in-process `@Tool` mechanism.

## Decision

MCP capability is split into two independent modules: `mcp/server/` and `mcp/client/`. The Server module registers domain capabilities (tools, resources, prompts) through Spring AI's MCP server adapter; every tool invocation passes through the same validation, authorisation, timeout, and error-handling pipeline used by in-process `@Tool` callbacks. The Client module owns a configurable registry of MCP server connections (`mcp.servers[]` YAML list), discovers tools/resources/prompts at startup, and contributes them to the LLM's available tool catalog through a Spring AI tool aggregator. Business logic (RAG, Chat agents) depends on a neutral `ToolRegistry` port rather than directly on Spring AI `McpServer` / `McpClient` types. MCP transport, auth, and connection lifecycle are confined to infrastructure adapters.

## Alternatives

1. **No MCP; implement everything as in-process `@Tool` methods** — skip the wire protocol entirely and only allow Java-based tool extensions.
2. **MCP Server only** — expose domain tools for external consumers, but do not consume external MCP servers internally.
3. **MCP Client only** — consume third-party MCP servers, but do not expose an MCP surface for others.
4. **Separate MCP gateway service (BFF-style)** — run MCP endpoints in a standalone service that the Spring Boot app calls via HTTP/gRPC.

## Trade-offs

- **Spring AI MCP support vs. hand-rolled MCP implementation**: Spring AI's MCP module is the natural path and keeps transport details aligned with the rest of the abstraction. If Spring AI's MCP coverage is partial at the adopted version (server vs. client, resources vs. prompts), the architecture allows thin custom adapters to fill the gap without rewriting the protocol.
- **Combined MCP (server+client) in the app vs. standalone MCP service**: Co-locating MCP with the main app keeps deployment simple, shares security/observability stack, and avoids a network hop for internal tools. A standalone MCP gateway would scale independently and isolate tool-calling blast radius, but doubles the deployment surface and complicates auth between services.
- **Full MCP feature matrix vs. tools-only**: Resources and prompts add surface area (discovery endpoints, URI scheme handling, prompt template rendering) that is not needed for basic agent workflows. Exposing them early fulfils the spec and demonstrates MCP breadth, at the cost of more modules to test and secure.

## Consequences

- **Positive**: Standardised protocol enables interoperability with a growing MCP ecosystem (Claude Desktop, IDEs, external agents); server + client symmetry means the platform participates as both provider and consumer in MCP networks; sharing security/observability tooling with in-process `@Tool` keeps the governance model single-sourced.
- **Negative**: Spring AI's MCP APIs are newer and may have breaking changes between snapshots; MCP server auth (token, mTLS, OAuth) must be layered on top of whatever Spring AI exposes; external MCP servers introduce untrusted third-party tool result payloads that need careful size limits and schema validation before being fed back to the LLM; tool-loop prevention must count MCP calls alongside in-process `@Tool` calls.
- **Mitigations**: Feature-flag MCP modules so they can be disabled if API churn is too high; wrap every MCP tool result with a size cap, schema validator, and "is trusted" marker; implement a global `max-tool-calls-per-request` counter that covers both `@Tool` and MCP-sourced invocations; document MCP connection strings and tokens as externalised secrets only; add an MCP integration-test profile that spins up a local in-process MCP server and calls it via the client to cover both directions.
