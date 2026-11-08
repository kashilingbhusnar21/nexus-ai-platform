# Structured Output — Feature Documentation

## Overview & Requirements

Structured Output turns free-form LLM text into strongly typed Java/JSON data. This feature
implements three related capabilities on top of the same `ChatClient` and prompt-template
infrastructure:

- **Entity extraction** — pull people, companies and addresses out of unstructured text.
- **Classification** — assign a category, priority, confidence and sentiment to a piece of text.
- **Summarization** — produce SHORT / DETAILED / BULLET / EXECUTIVE summaries.

The goal is that client code and REST responses never consume raw model prose. Extraction and
classification ask Spring AI to parse the model output directly into a `Map<String,Object>`, which
the service then maps onto typed records with defensive defaults.

Requirements satisfied (project specification):

- §12 Structured Output — LLM output converted into typed objects; JSON parsing delegated to
  Spring AI's structured-output mechanism (`.entity(...)`), not hand-rolled.
- §13 Summarization — `SHORT`, `DETAILED`, `BULLET`, `EXECUTIVE` modes using a reusable prompt template.
- §14 Classification — structured `category` / `priority` / `confidence` result.
- §9 DTO boundaries — no Spring AI internal object is exposed through REST; only DTO records.

## Implementation Details

| Class | Responsibility |
|-------|----------------|
| `src/main/java/com/nexusai/platform/controller/StructuredAiController.java` | Thin REST controller; binds `@Valid` request DTOs, delegates to the service, wraps in `ResponseEntity`. |
| `src/main/java/com/nexusai/platform/structured/StructuredAiService.java` | Service interface (reactive `Mono` API). |
| `src/main/java/com/nexusai/platform/structured/StructuredAiServiceImpl.java` | Builds the `ChatClient` prompt, resolves the prompt template, calls the model, maps the raw output to typed DTOs. |
| `src/main/java/com/nexusai/platform/structured/SummarizationMode.java` | Enum: `SHORT`, `DETAILED`, `BULLET`, `EXECUTIVE`. |
| `src/main/java/com/nexusai/platform/prompt/PromptResourceService.java` | Loads and interpolates `.st` prompt templates from the classpath. |
| `src/main/resources/prompts/extraction.st` | Extraction system prompt (target keys `person` / `company`). |
| `src/main/resources/prompts/classification.st` | Classification system prompt (JSON fields `category`, `priority`, `confidence`, `sentiment`, `reasoning`). |
| `src/main/resources/prompts/summarization.st` | Summarization system prompt with the per-mode rules. |

### Request flow

```mermaid
flowchart LR
    C[StructuredAiController] --> S[StructuredAiServiceImpl]
    S --> P[PromptResourceService.resolve]
    S --> CC[ChatClient - Spring AI]
    CC --> M[Google Gemini]
    M -->|Map or text| S
    S -->|typed DTO| C
```

Extraction and classification use Spring AI structured output via
`.call().entity(new ParameterizedTypeReference<Map<String,Object>>(){})`; the result is mapped by
`mapPerson` / `mapCompany` / `mapAddress` / `mapClassify`. Summarization uses `.call().content()`
and then post-processes the text: `parseBullets` for `BULLET` and `parseExecutive` for
`EXECUTIVE` (section labels `Context:`, `Key Findings:`, `Recommendations:`, `Decision Required:`).

Robustness details:

- All three methods wrap model interaction in `Mono.fromCallable(...)` on
  `Schedulers.boundedElastic()` (blocking SDK call off the event loop).
- Any failure is mapped to `SwBpmJsonApiException(ErrorCode.LLM_FAILURE, ...)` unless it is already
  an `SwBpmJsonApiException`.
- Mapping helpers are null-safe: `safeStr`, `safeInt`, `safeDbl` provide defaults; an unknown
  `priority` string falls back to `MEDIUM`.
- Response records are annotated `@JsonInclude(NON_NULL)`, so fields that do not apply to a given
  mode (e.g. `bullets` in `SHORT` mode) are omitted from JSON.

## API Specification

All endpoints are JSON in/out, hosted under `/api/v1/ai`, and (per
`src/main/java/com/nexusai/platform/security/SecurityConfig.java`) require authentication because they
match `/api/v1/**` → `authenticated()`.

| Method | Path | Auth | Description |
|--------|------|------|-------------|
| POST | `/api/v1/ai/extract` | Authenticated (JWT) | Extract person/company entities from `text`. |
| POST | `/api/v1/ai/summarize` | Authenticated (JWT) | Summarize `text` in the requested `mode`. |
| POST | `/api/v1/ai/classify` | Authenticated (JWT) | Classify `text` into category/priority/confidence. |

### `POST /api/v1/ai/extract`

Request (`ExtractRequest`):

```json
{
  "text": "John Smith is a 35 year old software engineer.",
  "entityType": "Person, Company"
}
```

`text` is required (max 50,000 chars); `entityType` is optional (max 200 chars, defaults to
`"Person, Company"`).

Response (`ExtractResponse`, non-null fields only):

```json
{
  "person": {
    "name": "John Smith",
    "age": 35,
    "profession": "Software Engineer"
  },
  "rawModelOutput": "{\"person\":{...}}"
}
```

### `POST /api/v1/ai/summarize`

Request (`SummarizeRequest`):

```json
{
  "text": "long quarterly report text ...",
  "mode": "BULLET",
  "maxSentences": 3,
  "customInstructions": "Focus on financial figures."
}
```

`mode` is required; `maxSentences` is 1–100; `customInstructions` max 500 chars.

Response (`SummarizeResponse`) — exactly one of `summary` / `bullets` / `executiveSummary` is
populated depending on `mode`:

```json
{
  "mode": "BULLET",
  "bullets": ["Revenue up 10%", "Costs flat", "Net margin expanded"],
  "latencyMs": 90,
  "originalLength": 1000,
  "summaryLength": 45
}
```

`EXECUTIVE` mode instead returns:

```json
{
  "mode": "EXECUTIVE",
  "executiveSummary": {
    "context": "Quarterly review prep",
    "keyFindings": "Revenue grew 18%.",
    "recommendations": "Launch pilot in Q3.",
    "decisionRequired": "Approve budget for pilot."
  },
  "latencyMs": 120
}
```

### `POST /api/v1/ai/classify`

Request (`ClassifyRequest`):

```json
{
  "text": "I cannot login to my account.",
  "allowedCategories": ["AUTHENTICATION", "BILLING", "SUPPORT"]
}
```

Response (`ClassifyResponse`):

```json
{
  "category": "AUTHENTICATION",
  "priority": "HIGH",
  "confidence": 0.92,
  "sentiment": "NEGATIVE",
  "latencyMs": 55,
  "reasoning": "Mentioned login failure."
}
```

`priority` is one of `LOW`, `MEDIUM`, `HIGH`, `CRITICAL`.

## Configuration

Bound via `src/main/java/com/nexusai/platform/config/AiProperties.java` (`@ConfigurationProperties(prefix = "ai")`).

| Property | Env var | Default | Description |
|----------|---------|---------|-------------|
| `ai.provider` | `AI_PROVIDER` | `google-genai` | Logical provider id (informational; used elsewhere in the platform). |
| `ai.chat.model` | `AI_CHAT_MODEL` | (empty) | Chat model override. |
| `ai.chat.temperature` | `AI_CHAT_TEMPERATURE` | (empty) | Temperature override. |
| `ai.chat.max-tokens` | `AI_CHAT_MAX_TOKENS` | (empty) | Max output tokens override. |
| `ai.chat.timeout-ms` | `AI_CHAT_TIMEOUT_MS` | `30000` | LLM call timeout. |
| `spring.ai.google.genai.chat.options.model` | `SPRING_AI_GOOGLE_GENAI_CHAT_MODEL` | `gemini-2.5-flash` | Effective model used by the default `ChatClient`. |
| `spring.ai.google.genai.chat.options.temperature` | `SPRING_AI_GOOGLE_GENAI_CHAT_TEMPERATURE` | `0.7` | Effective temperature used by the default `ChatClient`. |
| `spring.ai.google.genai.api-key` | `SPRING_AI_GOOGLE_GENAI_API_KEY` | (empty) | Provider API key (never hardcoded). |

> `StructuredAiServiceImpl` injects `AiProperties` but does not override model/temperature per
> request, so the structured calls use the `ChatClient` defaults configured under
> `spring.ai.google.genai.chat.options.*`.

## Dependencies

Relevant Gradle dependencies from `build.gradle`:

| Dependency | Why |
|------------|-----|
| `org.springframework.ai:spring-ai-starter-model-google-genai` | Provides the `ChatClient`/chat-model auto-configuration used for inference. |
| `org.springframework.boot:spring-boot-starter-webflux` | Reactive `Mono` controller/return types. |
| `org.springframework.boot:spring-boot-starter-validation` | Jakarta Bean Validation on the request DTOs. |
| `org.springframework.boot:spring-boot-starter-json` | Jackson (used for the `rawModelOutput` serialization in extraction). |

## Usage

```bash
# Entity extraction
curl -s -X POST http://localhost:8080/api/v1/ai/extract \
  -H "Content-Type: application/json" \
  -H "Authorization: Bearer $TOKEN" \
  -d '{"text":"John Smith is a 35 year old software engineer."}'

# Summarization (BULLET)
curl -s -X POST http://localhost:8080/api/v1/ai/summarize \
  -H "Content-Type: application/json" \
  -H "Authorization: Bearer $TOKEN" \
  -d '{"text":"long quarterly report text ...","mode":"BULLET","maxSentences":3}'

# Classification
curl -s -X POST http://localhost:8080/api/v1/ai/classify \
  -H "Content-Type: application/json" \
  -H "Authorization: Bearer $TOKEN" \
  -d '{"text":"I cannot login to my account.","allowedCategories":["AUTHENTICATION","BILLING","SUPPORT"]}'
```

## Testing

| Test class | Coverage |
|------------|----------|
| `src/test/java/com/nexusai/platform/controller/StructuredAiControllerTest.java` | `WebTestClient` tests: valid extract returns 200 + `person.name`, empty text → 400 `VALIDATION_ERROR`, BULLET summarize returns bullets, missing `mode` → 400, classify returns HIGH/0.92, empty body → 400. |
| `src/test/java/com/nexusai/platform/dto/StructuredAiDtoValidationTest.java` | Bean Validation boundaries: `NotBlank`, `Size`, `Min`/`Max`, `NotNull` on all three request DTOs. |
| `src/test/java/com/nexusai/platform/structured/StructuredAiServiceParsingTest.java` | Unit tests for the mapping helpers (`mapPerson`, `mapCompany`, `mapClassify`, `parseBullets`, `parseExecutive`) including fallbacks. |

## Related

- Learning doc: `[docs/learning/05-structured-output.md](../../learning/05-structured-output.md)`
