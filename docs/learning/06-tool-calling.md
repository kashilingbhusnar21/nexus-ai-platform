# Tool Calling

Tool calling (a.k.a. function calling) lets the LLM invoke application code at runtime. Instead of
inventing a weather value or trusting the model with arithmetic, you expose a set of typed methods;
the model decides which to call, supplies JSON arguments, and the framework executes the method and
feeds the result back.

## Concepts

- **Tool declaration.** A method annotated with Spring AI's `@Tool` (with `@ToolParam` on each
  argument) becomes callable by the model. The `description` text is what the model uses to decide
  when to call it — treat it as prompt engineering.
- **The tool loop.** User question → model proposes a tool call → framework executes it → the result
  is appended to the conversation → the model either calls another tool or produces the final answer.
- **Bounded autonomy.** Because the model can call tools repeatedly, you must cap the number of calls
  per request and make every tool validate its inputs and limit its output size.

## How it works in this codebase

`ToolAiController` exposes `POST /api/v1/ai/tools/chat`
(`src/main/java/com/nexusai/platform/controller/ToolAiController.java`), which delegates to
`ToolAiServiceImpl` (`src/main/java/com/nexusai/platform/tools/ToolAiServiceImpl.java`).

The service registers five tool beans plus any MCP callbacks:

```java
ChatClient.ChatClientRequestSpec request = chatClientBuilder.build()
        .prompt()
        .system(systemPrompt)
        .user(req.message())
        .tools(calculator, weather, dateTime, customerService, productSearch, mcpCallbacks);

String answer = request.call().content();
```

Registered tools:

| Bean | Tool names |
|------|-----------|
| `CalculatorTool` | `calculator_add`, `calculator_subtract`, `calculator_multiply`, `calculator_divide`, `calculator_power`, `calculator_sqrt` |
| `WeatherTool` | `weather_current` |
| `DateTimeTool` | `datetime_current_date`, `datetime_current_time`, `datetime_current_datetime`, `datetime_day_of_week`, `datetime_days_between`, `datetime_zone_offset` |
| `CustomerServiceTool` | `customer_get_by_id`, `customer_search` |
| `ProductSearchTool` | `product_get_by_id`, `product_search` |

Every tool records its invocation through `ToolExecutionTracker`
(`src/main/java/com/nexusai/platform/tools/ToolExecutionTracker.java`), which keeps records in a
`ThreadLocal` list. After the call, `ToolAiServiceImpl` drains the tracker and returns the audit in
the response. Because the ChatClient call is synchronous, the tool executions happen on the same
thread as the service method, so the thread-local capture is correct here.

## Tool security

Each tool applies guards before doing work, mirroring the spec's §25 requirements:

```java
// CalculatorTool.divide
if (Math.abs(b) < 1e-12) {
    throw new SwValidationException("Division by zero: divisor 'b' must be a non-zero numeric value");
}
```

- **Input validation** — null checks (`CalculatorTool.validateNotNull`), date-format parsing, city
  length, keyword length, price-window sanity (`minPrice <= maxPrice`).
- **Allowlisted operations** — only fixed read operations over seeded datasets; no arbitrary SQL.
- **Bounded output** — `customer_search` returns at most 10 rows, `product_search` at most 20.
- **Loop prevention** — `maxToolCalls` (validated 1–20) is written into the system prompt as a hard
  policy the model is told to respect.
- **Auditability** — every call's name, arguments, result (or error), duration and sequence is
  returned so callers can see exactly what happened.

## Example

```bash
curl -s -X POST http://localhost:8080/api/v1/ai/tools/chat \
  -H "Content-Type: application/json" \
  -d '{"message":"What is the weather in Dubai and what is 15% tip on $85?","maxToolCalls":5}'
```

A response with two executed tools:

```json
{
  "answer": "The weather in Dubai is Sunny at 34°C, and a 15% tip on $85 is $12.75 …",
  "toolCallCount": 2,
  "toolCalls": [
    {"sequence": 1, "toolName": "weather_current", "argumentsJson": "{\"city\":\"Dubai\"}", "resultJson": "{...}", "durationMs": 55},
    {"sequence": 2, "toolName": "calculator_multiply", "argumentsJson": "{\"a\":85,\"b\":0.15}", "resultJson": "12.75", "durationMs": 10}
  ]
}
```

## Common pitfalls

- **Vague tool descriptions.** The model only knows what your `description` says. Make it explicit
  about when to use the tool and what units/format the arguments take.
- **Unbounded loops.** Always cap the number of tool calls; a model can otherwise keep calling the
  same tool forever.
- **Leaking internals.** Return only what the model needs (bounded, read-only), never a raw table
  dump or arbitrary query capability.
- **Assuming thread safety of shared state.** `ToolExecutionTracker` is `ThreadLocal`-based; it must
  be drained at request boundaries and must not be treated as a global log.
- **Trusting model-supplied values.** Validate every argument inside the tool, even though the model
  is "trusted" — it can produce nulls, wrong types, or out-of-range values.

See the full feature documentation: `[docs/features/tools/README.md](../../features/tools/README.md)`.
