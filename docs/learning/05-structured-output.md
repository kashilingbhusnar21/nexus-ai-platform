# Structured Output

Structured Output is the practice of forcing an LLM to return data in a shape your program can
consume directly — a Java object or JSON — instead of free-form prose you then have to scrape.

## Concepts

- **Prompt-as-schema.** You describe the desired output fields (and their allowed values) in the
  system prompt; the model emits a JSON object matching that description.
- **Spring AI structured output.** Spring AI's `ChatClient` can convert the model's text into a
  typed value for you: `.call().entity(Type)` or `.call().entity(ParameterizedTypeReference)`.
  This hides the JSON parsing/deserialization, so you do not hand-roll `ObjectMapper` calls on the
  raw model output.
- **Defensive mapping.** Even with a good prompt, a model may omit fields or return an unexpected
  enum value. Always map raw output onto your DTOs with defaults and fallbacks.

## How it works in this codebase

The entry point is `StructuredAiController` under `/api/v1/ai`
(`src/main/java/com/nexusai/platform/controller/StructuredAiController.java`), delegating to
`StructuredAiServiceImpl` (`src/main/java/com/nexusai/platform/structured/StructuredAiServiceImpl.java`).

Three capabilities share the same shape:

| Capability | Endpoint | Spring AI call | Mapping |
|------------|----------|----------------|---------|
| Entity extraction | `POST /api/v1/ai/extract` | `.entity(TypeReference<Map<String,Object>>)` | `mapPerson` / `mapCompany` / `mapAddress` |
| Classification | `POST /api/v1/ai/classify` | `.entity(TypeReference<Map<String,Object>>)` | `mapClassify` |
| Summarization | `POST /api/v1/ai/summarize` | `.call().content()` | `parseBullets` / `parseExecutive` |

The flow is: resolve a prompt template through `PromptResourceService`, build a prompt with
`chatClientBuilder.build().prompt().system(...).user(...)`, execute, then map the result into a
`@JsonInclude(NON_NULL)` response record.

Here is the essence of extraction:

```java
Map<String, Object> raw = chatClientBuilder.build()
        .prompt()
        .system(systemPrompt)
        .user(request.text())
        .call()
        .entity(new ParameterizedTypeReference<Map<String, Object>>() {});

ExtractResponse.Person person = mapPerson(raw);
```

The prompt template (`src/main/resources/prompts/extraction.st`) defines the contract:

```text
Return a JSON object with top-level keys "person" and/or "company" as relevant.
For each person: name, age, profession, email, phone, address.
If a field cannot be confidently determined from the text, omit it from the JSON output.
```

Note the subtlety for summarization: because `BULLET` and `EXECUTIVE` have custom line-based
formats, the service takes plain text (`.content()`) and post-processes it rather than asking for a
JSON schema. `parseExecutive` splits on the labels `Context:`, `Key Findings:`,
`Recommendations:`, `Decision Required:`.

## Example

```bash
curl -s -X POST http://localhost:8080/api/v1/ai/classify \
  -H "Content-Type: application/json" \
  -d '{"text":"I cannot login to my account.","allowedCategories":["AUTHENTICATION","BILLING","SUPPORT"]}'
```

```json
{
  "category": "AUTHENTICATION",
  "priority": "HIGH",
  "confidence": 0.92,
  "sentiment": "NEGATIVE",
  "reasoning": "Mentioned login failure."
}
```

## Common pitfalls

- **Do not parse JSON by hand when the framework can do it.** Prefer `.entity(...)`; only fall back
  to manual parsing when the model's format is genuinely custom (as with `BULLET`/`EXECUTIVE`).
- **Always provide defaults.** `mapClassify` maps an unknown `priority` string to `MEDIUM` rather
  than throwing; `safeStr` / `safeInt` / `safeDbl` guard against missing or malformed values.
- **Run blocking model calls off the event loop.** In a WebFlux app, wrap them in
  `Mono.fromCallable(...).subscribeOn(Schedulers.boundedElastic())` as the service does.
- **Normalize failures.** Exceptions are mapped to `ErrorCode.LLM_FAILURE`, so callers get a single
  consistent error contract instead of provider-specific exceptions.
- **Keep the schema in the prompt and in the DTO in sync.** If you add a field to the DTO, describe
  it in the `.st` template too, otherwise the model will never produce it.

See the full feature documentation: `[docs/features/structured-output/README.md](../../features/structured-output/README.md)`.
