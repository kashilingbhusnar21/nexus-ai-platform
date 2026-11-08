# Tools (Tool Calling) — Feature Documentation

## Overview & Requirements

Tool calling lets the LLM decide, at runtime, to invoke a Java method to obtain facts it cannot
invent (arithmetic, weather, dates, customer records, product catalog). The platform registers a
fixed, allowlisted set of `@Tool`-annotated methods with the Spring AI `ChatClient`; the model
emits tool calls, Spring AI executes them, feeds the results back, and produces a final answer.

Requirements satisfied (project specification):

- §24 Tool Calling — custom tools (`CalculatorTool`, `WeatherTool`, `DateTimeTool`,
  `CustomerTool`/`ProductSearchTool`) invoked by the LLM; the tool lifecycle is documented below.
- §25 Tool Security — input validation, bounded result sizes, maximum tool calls per request,
  loop prevention, safe error handling.
- §26 Database Tool — allowlisted read-only operations (`customer_get_by_id`, `customer_search`,
  `product_get_by_id`, `product_search`); no arbitrary SQL is exposed.

## Implementation Details

| Class | Responsibility |
|-------|----------------|
| `src/main/java/com/nexusai/platform/controller/ToolAiController.java` | REST entry point `POST /api/v1/ai/tools/chat`. |
| `src/main/java/com/nexusai/platform/tools/ToolAiService.java` | Service interface. |
| `src/main/java/com/nexusai/platform/tools/ToolAiServiceImpl.java` | Builds the tool-augmented prompt, registers tool beans + MCP callbacks, executes the call, and assembles the tool-call audit. |
| `src/main/java/com/nexusai/platform/tools/ToolExecutionTracker.java` | Thread-local recorder of tool invocations (name, arguments, result, duration, sequence). |
| `src/main/java/com/nexusai/platform/tools/CalculatorTool.java` | Arithmetic: `calculator_add`, `calculator_subtract`, `calculator_multiply`, `calculator_divide`, `calculator_power`, `calculator_sqrt`. |
| `src/main/java/com/nexusai/platform/tools/WeatherTool.java` | `weather_current` (deterministic simulated weather for a known city set). |
| `src/main/java/com/nexusai/platform/tools/DateTimeTool.java` | `datetime_current_date`, `datetime_current_time`, `datetime_current_datetime`, `datetime_day_of_week`, `datetime_days_between`, `datetime_zone_offset`. |
| `src/main/java/com/nexusai/platform/tools/CustomerServiceTool.java` | `customer_get_by_id`, `customer_search` (seeded read-only dataset, max 10 results). |
| `src/main/java/com/nexusai/platform/tools/ProductSearchTool.java` | `product_get_by_id`, `product_search` (seeded read-only dataset, max 20 results). |

### Lifecycle

```mermaid
sequenceDiagram
    participant U as User
    participant S as ToolAiServiceImpl
    participant M as LLM (Gemini)
    participant T as Tool bean
    U->>S: POST /api/v1/ai/tools/chat
    S->>M: system policy + user message + registered tools
    M-->>S: tool call (name + JSON args)
    S->>T: invoke @Tool method (validated)
    T-->>S: result (recorded in ToolExecutionTracker)
    S->>M: tool result
    M-->>S: final answer
    S-->>U: answer + toolCalls audit + latency
```

`ToolAiServiceImpl.chatWithTools`:

1. `tracker.drainAndClear()` to reset any thread-local state before the request.
2. Resolves the system prompt (uses the caller-supplied `systemPrompt`, else builds one from the
   `chat-system` template) and appends a `[Tool Execution Policy]` block stating the max tool calls.
3. Registers local tools via `.tools(calculator, weather, dateTime, customerService, productSearch, mcpCallbacks)`,
   where `mcpCallbacks` are discovered from an optional `SyncMcpToolCallbackProvider` (MCP client
   integration, §30 in scope elsewhere). If MCP discovery fails it logs a warning and continues with
   local tools only.
4. Executes the synchronous call and drains the tracker to build the audit records. Records whose
   `resultJson` contains `"error":"` are surfaced in the `error` field instead of `resultJson`.

### Tool security controls

| Control | Where |
|---------|-------|
| Per-parameter validation | `Objects.requireNonNull` wrapped as `SwValidationException` (`CalculatorTool.validateNotNull`); explicit checks in the other tools. |
| Domain validation | divide-by-zero and negative-sqrt rejected; invalid date formats and unknown time zones rejected; empty search keywords rejected. |
| Bounded results | `customer_search` truncates to 10; `product_search` truncates to 20; keyword length caps (80 chars for customer search, 200 for city, 100 for product keyword handling). |
| Allowlist | Only the fixed `@Tool` methods are registered; no dynamic SQL or arbitrary class execution. |
| Loop prevention | Request-level `maxToolCalls` (validated 1–20, default 5) is embedded in the system-prompt policy telling the model to stop once the cap is reached. |
| Safe error handling | Tool failures throw `SwValidationException`; the overall call maps to `SwBpmJsonApiException(ErrorCode.TOOL_FAILURE, ...)`. |
| Audit trail | Every invocation is recorded with arguments, result (or error), duration and sequence. |

> Note: the loop-prevention cap is enforced through the prompt policy text and the validation bound
> on `maxToolCalls`; there is no hard server-side interceptor that aborts after N calls.

## API Specification

| Method | Path | Auth | Description |
|--------|------|------|-------------|
| POST | `/api/v1/ai/tools/chat` | Authenticated (JWT) | Single-turn, tool-augmented chat returning the answer plus a tool-call audit. |

Request (`ToolChatRequest`):

```json
{
  "message": "What's the weather in Dubai and what is 15% tip on $85?",
  "systemPrompt": null,
  "conversationId": "conv-42",
  "maxToolCalls": 5
}
```

Field rules: `message` required (max 20,000); `systemPrompt` max 10,000; `conversationId` max 80;
`maxToolCalls` 1–20 (defaults to 5 in `ToolAiServiceImpl`).

Response (`ToolChatResponse`):

```json
{
  "answer": "The weather in Dubai is Sunny at 34°C, and a 15% tip on $85 is $12.75 for a total of $97.75.",
  "conversationId": "conv-42",
  "model": "gemini-2.0-flash",
  "latencyMs": 380,
  "toolCallCount": 2,
  "toolCalls": [
    {
      "sequence": 1,
      "toolName": "weather_current",
      "argumentsJson": "{\"city\":\"Dubai\"}",
      "resultJson": "{...}",
      "durationMs": 55
    },
    {
      "sequence": 2,
      "toolName": "calculator_multiply",
      "argumentsJson": "{\"a\":85,\"b\":0.15}",
      "resultJson": "12.75",
      "durationMs": 10
    }
  ]
}
```

A failed tool call surfaces in the `error` field and omits `resultJson`, e.g.:

```json
{
  "sequence": 1,
  "toolName": "calculator_divide",
  "argumentsJson": "{\"a\":10,\"b\":0}",
  "durationMs": 12,
  "error": "{\"error\":\"DIVISION_BY_ZERO\"}"
}
```

`toolCalls` is omitted when no tool was invoked; `tokenUsage` is part of the DTO but is currently
serialized as `null`.

## Configuration

| Property | Env var | Default | Description |
|----------|---------|---------|-------------|
| `ai.chat.model` | `AI_CHAT_MODEL` | (empty) | Value reported as `model` in the response (falls back to `gemini-2.0-flash` in code when unset). |
| `ai.chat.max-tool-calls-per-request` | `AI_CHAT_MAX_TOOL_CALLS` | `10` | Documented platform cap (the effective per-request cap is `ToolChatRequest.maxToolCalls`, default 5). |
| `spring.ai.google.genai.api-key` | `SPRING_AI_GOOGLE_GENAI_API_KEY` | (empty) | Provider API key. |
| `mcp.*` / `spring.ai.mcp.*` | `MCP_*` | see `application.yml` | Controls whether MCP tool callbacks are discovered and added to the tool set. |

## Dependencies

| Dependency | Why |
|------------|-----|
| `org.springframework.ai:spring-ai-starter-model-google-genai` | `ChatClient` + tool-calling loop against Gemini. |
| `org.springframework.ai:spring-ai-starter-mcp-client-webflux` | Supplies `SyncMcpToolCallbackProvider` for discovering external MCP tools. |
| `org.springframework.ai:spring-ai-starter-mcp-server-webflux` | MCP server surface (tools/resources/prompts) used by the platform's own MCP server. |
| `org.springframework.boot:spring-boot-starter-webflux` | Reactive controller return types. |
| `org.springframework.boot:spring-boot-starter-validation` | Request DTO validation. |

Spring AI's `@Tool` / `@ToolParam` annotations (`org.springframework.ai.tool.annotation.*`) mark the
methods and parameters exposed to the model.

## Usage

```bash
# Weather + arithmetic in one request (expects 2 tool calls)
curl -s -X POST http://localhost:8080/api/v1/ai/tools/chat \
  -H "Content-Type: application/json" \
  -H "Authorization: Bearer $TOKEN" \
  -d '{"message":"What is the weather in Dubai and what is 15% tip on $85?","maxToolCalls":5,"conversationId":"conv-42"}'

# Customer lookup (allowlisted DB-style tool)
curl -s -X POST http://localhost:8080/api/v1/ai/tools/chat \
  -H "Content-Type: application/json" \
  -H "Authorization: Bearer $TOKEN" \
  -d '{"message":"Show me the details for customer 1005."}'
```

## Testing

| Test class | Coverage |
|------------|----------|
| `src/test/java/com/nexusai/platform/controller/ToolAiControllerTest.java` | `WebTestClient` tests: valid request returns answer + 2 audit records; empty message → 400; `maxToolCalls=21` → 400 (`VALIDATION_ERROR`); tool error surfaced in `error` field. |
| `src/test/java/com/nexusai/platform/dto/ToolAiDtoValidationTest.java` | Bean Validation boundaries on `ToolChatRequest` (`NotBlank`, `Size`, `Min`/`Max` including the 1–20 `maxToolCalls` loop guard). |
| `src/test/java/com/nexusai/platform/tools/ToolInputGuardTest.java` | Direct unit tests of every tool: arithmetic correctness, divide-by-zero/sqrt guards, weather/city validation, date parsing, customer/product allowlist behavior, result caps, sorting, and `ToolExecutionTracker` sequencing/drain. |

## Related

- Learning doc: `[docs/learning/06-tool-calling.md](../../learning/06-tool-calling.md)`
