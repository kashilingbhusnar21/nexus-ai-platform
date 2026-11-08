# Prompt — Feature Documentation

## Overview & Requirements

The prompt feature centralises reusable prompt templates so that prompt text is not
hardcoded across Java classes. Templates live as resources under
`src/main/resources/prompts/` and are loaded once at application startup by
`PromptResourceService`, then resolved with `{placeholder}` variables by the feature that
consumes them. It satisfies **Section 11 — Prompt Management** of the project
specification, which requires:

- Prompt templates stored under `src/main/resources/prompts/`.
- Templates such as `chat-system.st`, `rag-system.st`, `summarization.st`,
  `classification.st`, `sql-generation.st`.
- Demonstration of system prompts, user prompts, templates, variables, and few-shot
  examples.
- Prompts should not be hardcoded in Java when they are reusable.

## Implementation Details

| Class | Responsibility |
| --- | --- |
| `src/main/java/com/nexusai/platform/prompt/PromptResourceService.java` | Loads the known templates at `@PostConstruct`, exposes `getTemplate`, `templateNames`, and `resolve(name, variables)`. |
| `src/main/resources/prompts/*.st` | The template files themselves. |

### Loading

`PromptResourceService` defines a canonical name constant per template and a fixed
`KNOWN_TEMPLATES` set:

```java
public static final String CHAT_SYSTEM = "chat-system";
public static final String RAG_SYSTEM = "rag-system";
public static final String SUMMARIZATION = "summarization";
public static final String CLASSIFICATION = "classification";
public static final String SQL_GENERATION = "sql-generation";
public static final String EXTRACTION = "extraction";

public static final Set<String> KNOWN_TEMPLATES = Set.of(
        CHAT_SYSTEM, RAG_SYSTEM, SUMMARIZATION, CLASSIFICATION, SQL_GENERATION, EXTRACTION);
```

At startup `load()` reads each `prompts/<name>.st` from the classpath into an in-memory
`Map<String, String>`. Missing resources are logged at WARN and stored as an empty string.

### Resolution

`resolve(name, variables)` performs **simple token substitution** — for each entry it
replaces the literal token `{key}` with the value's `toString()`, using `""` for a `null`
value. It is not a full templating engine (no expression evaluation, loops, or escaping).
A `null` or empty variables map returns the raw template.

```java
public String resolve(String name, Map<String, Object> variables) {
    String template = getTemplate(name);           // throws if unknown
    if (variables == null || variables.isEmpty()) return template;
    String result = template;
    for (Map.Entry<String, Object> e : variables.entrySet()) {
        result = result.replace("{" + e.getKey() + "}", e.getValue() == null ? "" : e.getValue().toString());
    }
    return result;
}
```

`getTemplate(name)` throws
`src/main/java/com/nexusai/platform/exception/SwResourceNotFoundException.java`
(`RESOURCE_NOT_FOUND`, HTTP 404) for an unknown template name.

### Templates and consumers

| Template (`<name>.st`) | Canonical constant | Consumed by |
| --- | --- | --- |
| `chat-system.st` | `CHAT_SYSTEM` | `src/main/java/com/nexusai/platform/chat/ChatServiceImpl.java`, `src/main/java/com/nexusai/platform/tools/ToolAiServiceImpl.java` |
| `rag-system.st` | `RAG_SYSTEM` | `src/main/java/com/nexusai/platform/rag/InMemoryRagService.java`, `src/main/java/com/nexusai/platform/rag/advanced/AdvancedRagService.java` |
| `summarization.st` | `SUMMARIZATION` | `src/main/java/com/nexusai/platform/structured/StructuredAiServiceImpl.java` |
| `classification.st` | `CLASSIFICATION` | `src/main/java/com/nexusai/platform/structured/StructuredAiServiceImpl.java` |
| `sql-generation.st` | `SQL_GENERATION` | `src/main/java/com/nexusai/platform/sql/DefaultAiSqlService.java` |
| `extraction.st` | `EXTRACTION` | `src/main/java/com/nexusai/platform/structured/StructuredAiServiceImpl.java` |

`chat-system.st` declares a single variable, `{systemPrompt}`; `ChatServiceImpl` supplies
`systemPrompt`, `context` and `userMessage`, but only `{systemPrompt}` is substituted
because the template contains no other tokens:

```text
You are a helpful AI assistant.
{systemPrompt}

Please respond to the user's message in a clear and concise manner.
Conversation context (if any) is provided above.
```

When `ChatRequest.systemPrompt` is blank, `ChatServiceImpl` passes `""`, producing a
double-blank line after the first sentence.

### Not currently loaded

`src/main/resources/prompts/image-analysis.st` exists on disk but is **not** part of
`KNOWN_TEMPLATES`, so `PromptResourceService` never loads it. No Java class references it
(the multimodal feature builds its prompt elsewhere). It is effectively an unused resource.

```mermaid
flowchart LR
    Res["prompts/*.st"] --> PRS[PromptResourceService.load @PostConstruct]
    PRS --> Map["in-memory Map<String,String>"]
    Caller["ChatServiceImpl / StructuredAiServiceImpl / ..."] -->|resolve(name, vars)| PRS
    PRS -->|String prompt| Caller
```

## API Specification

The prompt feature exposes **no REST endpoints**. `PromptResourceService` is an internal
service consumed by other features. The interfaces it offers are:

| Member | Description |
| --- | --- |
| `getTemplate(String name)` | Returns the raw template; throws `SwResourceNotFoundException` if unknown. |
| `templateNames()` | Returns the immutable `KNOWN_TEMPLATES` set (6 names). |
| `resolve(String name, Map<String,Object> variables)` | Returns the template with `{key}` tokens substituted. |
| `CHAT_SYSTEM`, `RAG_SYSTEM`, `SUMMARIZATION`, `CLASSIFICATION`, `SQL_GENERATION`, `EXTRACTION` | Canonical name constants. |

### Example — resolved `chat-system`

Input variables:

```json
{ "systemPrompt": "Be very polite and concise." }
```

Resolved output:

```text
You are a helpful AI assistant.
Be very polite and concise.

Please respond to the user's message in a clear and concise manner.
Conversation context (if any) is provided above.
```

## Configuration

There is no externalised configuration for this feature. Template location is fixed in
code (`PromptResourceService.loadResource` reads `prompts/<name>.st` from the classpath),
and the set of templates is fixed by `KNOWN_TEMPLATES`. Only the six canonical names are
loadable.

## Dependencies

From `build.gradle`:

| Dependency | Why |
| --- | --- |
| `org.springframework:spring-core` (transitive via Spring Boot) | `ClassPathResource`, `StreamUtils` for reading templates. |
| `jakarta.annotation:jakarta.annotation-api` (transitive) | `@PostConstruct` on `load()`. |
| `org.springframework.boot:spring-boot-starter-webflux` | The consumers of this service are reactive `@Service` beans. |

No template engine (StringTemplate, Mustache, Thymeleaf) is on the classpath; `.st` is used
purely as a file extension and substitution is hand-rolled.

## Usage

Templates are used programmatically, not via HTTP. Typical pattern:

```java
String systemPrompt = prompts.resolve(
        PromptResourceService.CHAT_SYSTEM,
        Map.of("systemPrompt", "You are a concise assistant."));
```

To add a new template:

1. Create `src/main/resources/prompts/<name>.st` with `{variable}` placeholders.
2. Add a constant and register the name in `PromptResourceService.KNOWN_TEMPLATES`.
3. Call `prompts.resolve(<name>, variables)` from the consuming service.

## Testing

| Test class | Coverage |
| --- | --- |
| `src/test/java/com/nexusai/platform/prompt/PromptResourceServiceTest.java` | All six templates are non-null/non-blank and `templateNames()` has size 6; `resolve` substitutes `{systemPrompt}` while retaining static text; no-variable resolve retains the static prefix; unknown template name throws `SwResourceNotFoundException`; `null` variables map returns the raw template; `null` variable value substitutes to empty string. |

## Related

- Learning doc: `[docs/learning/04-prompt-engineering.md](../../learning/04-prompt-engineering.md)`
- `[chat feature](../chat/README.md)`
