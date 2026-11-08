# MCP (Model Context Protocol) — Feature Documentation

## Overview & Requirements

Model Context Protocol (MCP) is an open wire protocol that lets an LLM host discover and invoke
capabilities (tools, resources, prompts) exposed by an external process, instead of relying only on
in-process `@Tool`-annotated Java methods. This platform participates on **both sides** of the
protocol:

- **MCP Server** — exposes its own demo capabilities (tools, resources, prompts) over a
  streamable-HTTP MCP endpoint, so external MCP clients (IDEs, agents, third-party apps) can
  discover and call them.
- **MCP Client** — connects to zero or more configurable external MCP servers, discovers their
  capabilities, merges them with the platform's declared server list, and (via Spring AI's
  `SyncMcpToolCallbackProvider`) contributes external tools to the LLM's tool catalog used by the
  tool-calling feature.

Requirements satisfied (project specification):

- §28 MCP Server — MCP tools, resources and prompts exposed by the platform.
- §29 MCP Client — the application can connect to configurable external MCP servers, discover their
  tools/resources/prompts, and let the LLM invoke the discovered tools.

Related decision record: `docs/adr/ADR-004-MCP-architecture.md`.

## Implementation Details

### Server side — exposing capabilities

The annotation classes carry Spring AI's `@McpTool` / `@McpResource` / `@McpPrompt` annotations; the
MCP server annotation scanner auto-registers every annotated method on a Spring bean. Each method
**delegates** to a shared registry so the MCP wire surface and the REST `/api/v1/mcp` surface share
one source of truth.

| Class | Responsibility |
|-------|----------------|
| `src/main/java/com/nexusai/platform/mcp/McpServerTools.java` | `@McpTool` methods `calculate`, `getCustomer`, `searchCustomers`, `searchProducts`, `getWeather`; delegates to `McpToolRegistry`. |
| `src/main/java/com/nexusai/platform/mcp/McpServerResources.java` | `@McpResource` methods for `customer://{id}`, `product://{id}`, `documentation://spring-ai`; delegates to `McpResourceRegistry`. |
| `src/main/java/com/nexusai/platform/mcp/McpServerPrompts.java` | `@McpPrompt` methods `customer-summary`, `product-analysis`, `technical-analysis`; delegates to `McpPromptRegistry`. |
| `src/main/java/com/nexusai/platform/mcp/McpToolRegistry.java` | In-memory tool registry: specs (name/description/JSON-schema) + handlers; also hosts the shared arithmetic evaluator. |
| `src/main/java/com/nexusai/platform/mcp/McpResourceRegistry.java` | In-memory resource registry: URI template + resolver. |
| `src/main/java/com/nexusai/platform/mcp/McpPromptRegistry.java` | In-memory prompt registry: name + arguments + renderer. |

The `McpToolRegistry` is one half of the tool definition. The tool shapes are:

| Tool | Parameters | Notes |
|------|-----------|-------|
| `calculate` | `expression` (string, required) | Sanitized arithmetic expression; only digits and `+ - * / ( ) .` tokens survive. |
| `getCustomer` | `id` (string, required) | Deterministic demo profile. |
| `searchCustomers` | `keyword` (required), `limit` (integer, optional) | Default 5, clamped to 1–50. |
| `searchProducts` | `keyword` (required), `category` (optional) | Deterministic demo catalog. |
| `getWeather` | `city` (string, required) | Deterministic pseudo-weather derived from the city hash. |

Resources and prompts:

| Resource URI template | MIME type | Description |
|-----------------------|-----------|-------------|
| `customer://{id}` | `application/json` | Customer profile by id. |
| `product://{id}` | `application/json` | Product details by id. |
| `documentation://spring-ai` | `text/markdown` | Spring AI reference entrypoint. |

| Prompt | Arguments | Description |
|--------|-----------|-------------|
| `customer-summary` | `customerId` | Concise customer summary. |
| `product-analysis` | `productId`, `audience` (optional) | Structured product analysis. |
| `technical-analysis` | `description`, `constraints` (optional) | Technical analysis of a feature/issue. |

### Client side — consuming external servers

`McpIntegrationService` (`src/main/java/com/nexusai/platform/mcp/McpIntegrationService.java`) builds the
discovery view. It merges two sources:

1. **Declared servers** — the application property list `mcp.servers` (bound by
   `src/main/java/com/nexusai/platform/config/McpProperties.java`, prefix `mcp`).
2. **Live clients** — the `McpSyncClient` beans auto-configured by Spring AI from
   `spring.ai.mcp.client.streamable-http.connections.<name>`. These are injected with
   `ObjectProvider<List<McpSyncClient>>`, so the service still works when the MCP client is disabled
   or when no external server is declared.

For each declared server it reports a status:

| Status | Meaning |
|--------|---------|
| `CONNECTED` | A live `McpSyncClient` exists for the server name; tools/resources/prompts are queried over the wire and the counts are reported. |
| `ERROR` | A live client exists but a discovery call (`listTools`/`listResources`/`listPrompts`) threw — the failure is captured in `note` rather than propagated. |
| `REGISTERED` | Declared in `mcp.servers` but no live client is connected. |

Live clients that are **not** declared in `mcp.servers` are still reported (as `CONNECTED`), so
externally auto-configured connections appear automatically.

```mermaid
flowchart LR
    A[mcp.servers list] --> M[McpIntegrationService.discovery]
    B[spring.ai.mcp.client.streamable-http.connections] --> C[McpSyncClient beans]
    C --> M
    L[McpToolRegistry / ResourceRegistry / PromptRegistry] --> M
    M --> D[McpServerDiscoverySummary<br/>servers + tools + resources + prompts]
    C -. SyncMcpToolCallbackProvider .-> T[ToolAiServiceImpl tool catalog]
```

### Tool-calling integration

`src/main/java/com/nexusai/platform/tools/ToolAiServiceImpl.java` injects an optional
`ObjectProvider<SyncMcpToolCallbackProvider>` and registers the discovered MCP callbacks alongside
the local `@Tool` beans:

```java
ToolCallback[] mcpCallbacks = mcpToolCallbacks();
...
ChatClient.ChatClientRequestSpec request = chatClientBuilder.build()
        .prompt()
        .system(systemPrompt)
        .user(req.message())
        .tools(calculator, weather, dateTime, customerService, productSearch, mcpCallbacks);
```

If MCP discovery is unavailable (`SyncMcpToolCallbackProvider` is absent or `getToolCallbacks()`
throws), the warning is logged and the request proceeds with local tools only — MCP is never a hard
dependency of tool-enabled chat.

## API Specification

The embedded MCP server's streamable-HTTP wire endpoint is `/mcp` (configurable via
`spring.ai.mcp.server.streamable-http.mcp-endpoint`) and is `permitAll()` in
`src/main/java/com/nexusai/platform/security/SecurityConfig.java`. The REST surface below
(`/api/v1/mcp/**`) is `authenticated()`.

| Method | Path | Auth | Description |
|--------|------|------|-------------|
| GET | `/api/v1/mcp/discovery` | Authenticated | Merged discovery summary (declared + live servers) plus local capabilities. |
| GET | `/api/v1/mcp/tools` | Authenticated | List of locally registered tool specs. |
| POST | `/api/v1/mcp/tools/{toolName}/invoke` | Authenticated | Invoke a local MCP tool. |
| GET | `/api/v1/mcp/resources` | Authenticated | List of locally registered resource specs. |
| POST | `/api/v1/mcp/resources/resolve` | Authenticated | Resolve a resource URI template with parameters. |
| GET | `/api/v1/mcp/prompts` | Authenticated | List of locally registered prompt specs. |
| POST | `/api/v1/mcp/prompts/resolve` | Authenticated | Render a prompt with variables. |

### GET `/api/v1/mcp/discovery`

Response (`McpServerDiscoverySummary`):

```json
{
  "servers": [
    {
      "name": "demo-server",
      "url": "http://localhost:8081",
      "timeoutMs": 5000,
      "status": "REGISTERED",
      "note": "Declared in mcp.servers; no live MCP client connected (configure spring.ai.mcp.client.streamable-http.connections).",
      "toolCount": 0,
      "resourceCount": 0,
      "promptCount": 0
    }
  ],
  "tools": ["calculate", "getCustomer", "searchCustomers", "searchProducts", "getWeather"],
  "resources": ["customer://{id}", "product://{id}", "documentation://spring-ai"],
  "prompts": ["customer-summary", "product-analysis", "technical-analysis"],
  "observedAt": "2026-11-08T09:00:00Z"
}
```

### POST `/api/v1/mcp/tools/{toolName}/invoke`

Optional `?server=<name>` is only a **hint** echoed into the response envelope — the call always
executes the platform's local registry, it is not routed to the hinted external server. The request
body is an optional `Map<String,String>` of arguments.

Request:

```json
{ "expression": "(2+3)*4" }
```

Response (envelope built by `McpIntegrationService.invokeTool`):

```json
{
  "tool": "calculate",
  "server": null,
  "result": { "expression": "(2+3)*4", "result": 20.0 },
  "invokedAt": "2026-11-08T09:00:00Z"
}
```

Unknown tools or blank `toolName` produce `SwValidationException` → `400 VALIDATION_ERROR`.

### GET `/api/v1/mcp/tools`

Response is the list of `McpToolRegistry.ToolSpec` records (name, description, `inputSchema`). The
record also carries an internal `handler` function used for execution:

```json
[
  {
    "name": "searchCustomers",
    "description": "Search customers by keyword",
    "inputSchema": {
      "keyword": { "type": "string", "description": "search keyword (name/email)", "required": true },
      "limit":   { "type": "integer", "description": "max results, default 5", "required": false }
    }
  }
]
```

### POST `/api/v1/mcp/resources/resolve`

Request (`ResourceResolveRequest`, validated: `uriTemplate` required, max 255 chars):

```json
{ "uriTemplate": "customer://{id}", "params": { "id": "42" } }
```

Response (resolved value, shape depends on the resource):

```json
{ "id": "42", "name": "Customer 42", "tier": "PREMIUM", "source": "mcp-resource" }
```

### POST `/api/v1/mcp/prompts/resolve`

Request (`PromptResolveRequest`, validated: `name` required, max 100 chars):

```json
{ "name": "customer-summary", "variables": { "customerId": "C-100" } }
```

Response (`text/plain`-style rendered prompt as JSON string):

```json
"Generate a concise customer summary for customer id=C-100.\nInclude name, tier, recent activity, and any notable flags.\nKeep it under 120 words.\n"
```

## Configuration

Server/client settings live under `spring.ai.mcp.client.*` / `spring.ai.mcp.server.*`
(`src/main/resources/application.yml`). The application-level declared-server list is `mcp.servers`
(bound by `McpProperties`).

| Property | Env var | Default | Description |
|----------|---------|---------|-------------|
| `spring.ai.mcp.server.enabled` | `MCP_SERVER_ENABLED` | `true` | Enable the embedded MCP server. |
| `spring.ai.mcp.server.name` | `MCP_SERVER_NAME` | `nexus-ai-platform` | Server identity advertised to clients. |
| `spring.ai.mcp.server.version` | `MCP_SERVER_VERSION` | `0.1.0` | Server version. |
| `spring.ai.mcp.server.type` | `MCP_SERVER_TYPE` | `SYNC` | Server type. |
| `spring.ai.mcp.server.protocol` | `MCP_SERVER_PROTOCOL` | `STREAMABLE` | Transport protocol. |
| `spring.ai.mcp.server.streamable-http.mcp-endpoint` | `MCP_SERVER_ENDPOINT` | `/mcp` | Wire endpoint path. |
| `spring.ai.mcp.client.enabled` | `MCP_CLIENT_ENABLED` | `true` | Enable the MCP client. |
| `spring.ai.mcp.client.name` | `MCP_CLIENT_NAME` | `nexus-ai-platform` | Client identity. |
| `spring.ai.mcp.client.version` | `MCP_CLIENT_VERSION` | `0.1.0` | Client version. |
| `spring.ai.mcp.client.type` | `MCP_CLIENT_TYPE` | `SYNC` | Client type. |
| `spring.ai.mcp.client.initialized` | – | `true` | Initialize the client at startup. |
| `spring.ai.mcp.client.request-timeout` | `MCP_CLIENT_REQUEST_TIMEOUT` | `20s` | Per-request timeout to external servers. |
| `spring.ai.mcp.client.toolcallback.enabled` | – | `true` | Register MCP tools as `ToolCallback`s for the LLM. |
| `spring.ai.mcp.client.streamable-http.connections.<name>.url` | – | *(unset)* | External server base URL. |
| `spring.ai.mcp.client.streamable-http.connections.<name>.endpoint` | – | `/mcp` | External server endpoint path. |
| `mcp.servers[].name` | – | `[]` | Declared external server name (reported by discovery). |
| `mcp.servers[].url` | – | – | Declared external server URL. |
| `mcp.servers[].timeoutMs` | – | – | Discovery timeout for this server (defaults to 5 000 ms when unset). |

### Gotcha: do not declare an empty `connections` map

In YAML, writing an empty flow mapping for the connections key causes Spring Boot to flatten it into
an empty `String`, and property binding then fails. **Omit the key entirely** when no external
servers are configured, and add individual `<name>` entries only when needed:

```yaml
spring:
  ai:
    mcp:
      client:
        streamable-http:
          connections:
            demo-server:
              url: http://localhost:8081
              endpoint: /mcp
```

## Dependencies

From `build.gradle`:

| Dependency | Why |
|------------|-----|
| `org.springframework.ai:spring-ai-starter-mcp-server-webflux` | Supplies the MCP server adapter that scans `@McpTool` / `@McpResource` / `@McpPrompt` and exposes the streamable-HTTP endpoint. |
| `org.springframework.ai:spring-ai-starter-mcp-client-webflux` | Auto-configures `McpSyncClient` beans and `SyncMcpToolCallbackProvider` for discovering and invoking external MCP servers. |
| `org.springframework.ai:spring-ai-starter-model-google-genai` | `ChatClient` used by tool-enabled chat that merges MCP callbacks. |
| `org.springframework.boot:spring-boot-starter-webflux` | Reactive `Mono`-returning controllers. |

## Usage

Inspect discovery and invoke a local tool (JWT assumed for `/api/v1/**`):

```bash
# Discovery: declared + live servers, plus local capabilities
curl -s http://localhost:8080/api/v1/mcp/discovery -H "Authorization: Bearer $TOKEN"

# List local tools
curl -s http://localhost:8080/api/v1/mcp/tools -H "Authorization: Bearer $TOKEN"

# Invoke a local tool (optional ?server= hint is echoed, not routed)
curl -s -X POST "http://localhost:8080/api/v1/mcp/tools/calculate/invoke" \
  -H "Content-Type: application/json" -H "Authorization: Bearer $TOKEN" \
  -d '{"expression":"(2+3)*4"}'

# Resolve a resource
curl -s -X POST http://localhost:8080/api/v1/mcp/resources/resolve \
  -H "Content-Type: application/json" -H "Authorization: Bearer $TOKEN" \
  -d '{"uriTemplate":"customer://{id}","params":{"id":"42"}}'

# Render a prompt
curl -s -X POST http://localhost:8080/api/v1/mcp/prompts/resolve \
  -H "Content-Type: application/json" -H "Authorization: Bearer $TOKEN" \
  -d '{"name":"technical-analysis","variables":{"description":"Add caching","constraints":"must be fast"}}'
```

### Connecting an external MCP client to this server

The platform's MCP server is reachable at `http://<host>:8080/mcp` (streamable-HTTP). Point any MCP
client at that URL, for example:

```json
{
  "mcpServers": {
    "nexus-ai-platform": {
      "url": "http://localhost:8080/mcp"
    }
  }
}
```

### Declaring external servers this client connects to

Add one entry per server under `spring.ai.mcp.client.streamable-http.connections` (see the Gotcha
above). A declared server is reported as `REGISTERED` until a live connection is established, then
`CONNECTED` with live capability counts:

```yaml
mcp:
  servers:
    - name: demo-server
      url: ${MCP_SERVER_URL:http://localhost:8081}
      timeout-ms: 5000
```

## Testing

| Test class | Coverage |
|------------|----------|
| `src/test/java/com/nexusai/platform/mcp/McpIntegrationServiceTest.java` | Discovery merging: declared server without a live client → `REGISTERED`; matching live client → `CONNECTED` with live tool/resource/prompt counts; failing live client → `ERROR` with the cause in `note`; undeclared live client still included; no servers configured → empty server list but non-empty local capability lists. |
| `src/test/java/com/nexusai/platform/mcp/McpServerComponentsTest.java` | Direct invocation of the annotated server methods: arithmetic result, customer lookup, `searchCustomers` limit/default, product search, weather, resource JSON serialization, markdown documentation resource, and prompt argument injection. |

## Related

- Learning doc: `[docs/learning/10-mcp.md](../../learning/10-mcp.md)`
- Tool-calling feature: `[docs/features/tools/README.md](../tools/README.md)`
- Rate limiting of `/api/v1/mcp/**`: `[docs/features/rate-limiting/README.md](../rate-limiting/README.md)`
- Decision record: `docs/adr/ADR-004-MCP-architecture.md`
