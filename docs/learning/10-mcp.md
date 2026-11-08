# MCP

Model Context Protocol (MCP) is an open protocol for connecting an LLM host to external capability
providers. Instead of hard-wiring every capability as a Java `@Tool`, MCP lets a process advertise
**tools** (callable functions), **resources** (addressable read-only data) and **prompts** (reusable
prompt templates) over a standard wire protocol. A host can then discover and invoke those
capabilities from any MCP server — and, symmetrically, expose its own capabilities to external MCP
clients.

Full details: `[docs/features/mcp/README.md](../../features/mcp/README.md)`.

## Concepts

| Concept | Meaning | This project |
|---------|---------|--------------|
| MCP Server | Exposes tools/resources/prompts over the wire. | Embedded server at `/mcp` (streamable-HTTP). |
| MCP Client | Connects to servers and discovers/invokes their capabilities. | `McpIntegrationService` + Spring AI `McpSyncClient` beans. |
| Tool | A function the model can call. | `calculate`, `getCustomer`, `searchCustomers`, `searchProducts`, `getWeather`. |
| Resource | Read-only data addressed by URI. | `customer://{id}`, `product://{id}`, `documentation://spring-ai`. |
| Prompt | A server-provided reusable prompt template. | `customer-summary`, `product-analysis`, `technical-analysis`. |

## How it works in this codebase

The server surface is annotation-driven. Spring AI's MCP server scanner auto-registers every
`@McpTool` / `@McpResource` / `@McpPrompt` method on a Spring bean. Here those annotations live on
thin classes that **delegate** to shared registries, so the wire surface and the REST surface share
one implementation:

- `src/main/java/com/nexusai/platform/mcp/McpServerTools.java` → `McpToolRegistry`
- `src/main/java/com/nexusai/platform/mcp/McpServerResources.java` → `McpResourceRegistry`
- `src/main/java/com/nexusai/platform/mcp/McpServerPrompts.java` → `McpPromptRegistry`

The client/discovery surface is `src/main/java/com/nexusai/platform/mcp/McpIntegrationService.java`. It
merges the application's declared servers (`mcp.servers`) with the live `McpSyncClient` beans
auto-configured from `spring.ai.mcp.client.streamable-http.connections`, and reports each server as
`CONNECTED`, `ERROR` or `REGISTERED`. `McpController` exposes this via `GET /api/v1/mcp/discovery`.

Finally, `src/main/java/com/nexusai/platform/tools/ToolAiServiceImpl.java` registers the MCP tool
callbacks (via `SyncMcpToolCallbackProvider`) **alongside** the local `@Tool` beans, so the LLM can
call both local and remote tools in one request.

```mermaid
flowchart LR
    Client -->|HTTP| McpController
    McpController --> McpIntegrationService
    McpIntegrationService --> Registries[Tool/Resource/Prompt Registries]
    McpIntegrationService --> SyncMcpClient
    SyncMcpClient -->|MCP wire| ExternalServer[External MCP Server]
    ExternalClients[External MCP Clients] -->|/mcp| ServerBeans[McpServerTools/Resources/Prompts]
```

## A short example

Invoke a platform tool over REST (the wire endpoint `/mcp` is what external clients use):

```bash
curl -s -X POST "http://localhost:8080/api/v1/mcp/tools/calculate/invoke" \
  -H "Content-Type: application/json" -H "Authorization: Bearer $TOKEN" \
  -d '{"expression":"(2+3)*4"}'
# -> {"tool":"calculate","server":null,"result":{"expression":"(2+3)*4","result":20.0},"invokedAt":"..."}
```

Wire an external client to this server by pointing it at `http://localhost:8080/mcp`.

## Common pitfalls

- **Do not write `connections: {}` in YAML.** Spring Boot flattens an empty flow map into an empty
  `String`, and binding fails. Omit the key entirely when no external servers are configured.
- `mcp.servers` (declared, for discovery/visibility) and
  `spring.ai.mcp.client.streamable-http.connections` (live clients) are **different** things. A
  declared server with no live client is reported as `REGISTERED`, not `CONNECTED`.
- The `?server=` query parameter on the invoke endpoint is only a hint echoed into the response; the
  call always runs the local registry.
- `/mcp` and `/mcp/**` are `permitAll()` (the wire endpoint), but the REST surface
  `/api/v1/mcp/**` requires authentication.
- Registering remote MCP tools alongside local ones means tool-loop prevention must count both; the
  request-level `maxToolCalls` cap in `ToolAiServiceImpl` states the policy to the model.
