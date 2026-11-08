# Prompt Engineering

This tutorial explains how reusable prompt templates are managed in the reference platform
and why prompt text should not be hardcoded in Java. For the full reference see the
[`prompt` feature doc](../../features/prompt/README.md).

## Concepts

A prompt is the instruction text you send to the model. Prompt engineering is the practice
of structuring that text deliberately:

- **System prompt** — sets the model's role and global rules for the exchange.
- **User prompt** — the specific task or question.
- **Template + variables** — a prompt with slots filled at runtime (e.g. a document, a
  question, a list of categories), so the same structure is reused across calls.
- **Few-shot examples** — worked examples embedded in the prompt that steer the model's
  output format.

Keeping prompts as resources (not string literals) means they can be reviewed, versioned and
updated without recompiling Java.

## How it works in this codebase

Templates live under `src/main/resources/prompts/` as `<name>.st` files and are managed by
`src/main/java/com/nexusai/platform/prompt/PromptResourceService.java`.

- At startup (`@PostConstruct load()`), the service reads the six names in `KNOWN_TEMPLATES`
  from the classpath into an in-memory map.
- `getTemplate(name)` returns the raw text and throws `SwResourceNotFoundException`
  (HTTP 404) for an unknown name.
- `resolve(name, variables)` substitutes each `{key}` token with the provided value (`""`
  for `null`). It is a plain string replacement — not a template engine.

The canonical names and files:

| Constant | File | Consumer |
| --- | --- | --- |
| `CHAT_SYSTEM` | `prompts/chat-system.st` | `ChatServiceImpl`, `ToolAiServiceImpl` |
| `RAG_SYSTEM` | `prompts/rag-system.st` | `InMemoryRagService`, `AdvancedRagService` |
| `SUMMARIZATION` | `prompts/summarization.st` | `StructuredAiServiceImpl` |
| `CLASSIFICATION` | `prompts/classification.st` | `StructuredAiServiceImpl` |
| `SQL_GENERATION` | `prompts/sql-generation.st` | `DefaultAiSqlService` |
| `EXTRACTION` | `prompts/extraction.st` | `StructuredAiServiceImpl` |

## Example

`prompts/chat-system.st`:

```text
You are a helpful AI assistant.
{systemPrompt}

Please respond to the user's message in a clear and concise manner.
Conversation context (if any) is provided above.
```

Resolving it from Java:

```java
String systemPrompt = prompts.resolve(
        PromptResourceService.CHAT_SYSTEM,
        Map.of("systemPrompt", "Be very polite and concise."));
```

produces:

```text
You are a helpful AI assistant.
Be very polite and concise.

Please respond to the user's message in a clear and concise manner.
Conversation context (if any) is provided above.
```

A more structured example is `prompts/classification.st`, which pins the output contract and
declares its slots (`{allowedCategories}`, `{text}`) — it is a JSON-schema-in-prose prompt:

```text
Classify the provided text. Return ONLY a valid JSON object with the following fields:
- category (string): best-fitting category label.
- priority (enum string): one of LOW, MEDIUM, HIGH, CRITICAL.
- confidence (number between 0.0 and 1.0): model-assigned confidence.
...
Never return the JSON wrapped in markdown fences, prose, or any text outside the JSON object itself.
```

## Common pitfalls

- **`{key}` is a literal token, not an expression.** Only exact matching keys are replaced;
  there is no default syntax, escaping, or nested evaluation. A template token with no
  matching variable is left in the output verbatim.
- **Only the six registered templates are loadable.** `image-analysis.st` exists on disk but
  is not in `KNOWN_TEMPLATES`, so `getTemplate("image-analysis")` throws
  `SwResourceNotFoundException`. Add a constant and register the name to use a new file.
- **`chat-system.st` uses only `{systemPrompt}`.** `ChatServiceImpl` passes `context` and
  `userMessage` too, but since the template has no such tokens they are ignored.
- **No few-shot examples are present.** The specification asks the module to *demonstrate*
  few-shot prompts (Section 11); no template in `prompts/` currently contains embedded
  examples. This is a gap against the spec.
- **Blank system prompt leaves an empty line.** With no `systemPrompt`, the substituted value
  is `""`, so a blank line appears after the first sentence — harmless but visible.
- **Missing resources fail soft at load.** `loadResource(...)` logs a WARN and stores `""`
  for a resource that cannot be read, so a packaging mistake surfaces as an empty prompt
  rather than a startup failure.
