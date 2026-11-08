# Chat — Feature Documentation

## Overview & Requirements

The chat feature is the primary entry point for sending a user message to the configured
large language model (LLM) and receiving a single, complete answer. It is backed by
Spring AI's `ChatClient` and the Google GenAI (Gemini) model starter.

This feature satisfies **Section 8 — Chat Module** of the project specification. The
specification requires:

- A `chat/` service module plus REST endpoints for a single message exchange.
- Support for a system prompt, user message, conversation ID, model selection,
  temperature, max output tokens, streaming, and chat history.
- Conversation-management endpoints (`conversation` create, get, delete).
- Spring AI internal classes must **not** be exposed directly through REST responses.

Conversation state itself is owned by the memory feature and reached through the
`ConversationMemoryService` port — see `[memory feature](../memory/README.md)`.

> Legacy endpoints (`POST /api/chat`, `POST /api/v1/chat/helloGemeni`) are retained for
> backward compatibility. They are marked `@Deprecated(forRemoval = true)` and delegate to
> `GeminiService`, bypassing the memory-aware `ChatService`.

## Implementation Details

| Class | Responsibility |
| --- | --- |
| `src/main/java/com/nexusai/platform/controller/ChatController.java` | Thin REST layer. Maps `/api/v1/chat*`; delegates to `ChatService` / `GeminiService`. Holds the deprecated legacy endpoints. |
| `src/main/java/com/nexusai/platform/chat/ChatService.java` | Domain interface. Declares `chat`, `stream`, and conversation CRUD, plus the nested `CreateConversationRequest(title, userIdNullable)` record. |
| `src/main/java/com/nexusai/platform/chat/ChatServiceImpl.java` | Core implementation: prompt assembly, model call, token-usage extraction, and turn persistence. |
| `src/main/java/com/nexusai/platform/service/GeminiService.java` | Minimal `ChatClient` wrapper used only by the deprecated legacy endpoints. |
| `src/main/java/com/nexusai/platform/prompt/PromptResourceService.java` | Resolves the `chat-system` template that seeds the system prompt. |
| `src/main/java/com/nexusai/platform/memory/ConversationMemoryService.java` | Persists and retrieves conversation history. |

### Request flow (`POST /api/v1/chat`)

```mermaid
sequenceDiagram
    participant Client
    participant ChatController
    participant ChatServiceImpl
    participant PromptResourceService
    participant ConversationMemoryService
    participant Gemini as ChatClient (Google GenAI)

    Client->>ChatController: POST /api/v1/chat {message, conversationId?}
    ChatController->>ChatServiceImpl: chat(ChatRequest)
    ChatServiceImpl->>ConversationMemoryService: getOrCreate(id)
    ConversationMemoryService-->>ChatServiceImpl: Conversation
    ChatServiceImpl->>ConversationMemoryService: history(id)
    ConversationMemoryService-->>ChatServiceImpl: List<ChatMessage>
    ChatServiceImpl->>PromptResourceService: resolve("chat-system", vars)
    PromptResourceService-->>ChatServiceImpl: system prompt text
    ChatServiceImpl->>Gemini: prompt().system(...).user(history+message).call()
    Gemini-->>ChatServiceImpl: ChatResponse (text + usage)
    ChatServiceImpl->>ConversationMemoryService: append(USER), append(ASSISTANT)
    ChatServiceImpl-->>ChatController: ChatResponse DTO
    ChatController-->>Client: 200 OK (JSON)
```

Key behaviours in `ChatServiceImpl.chat(...)`:

1. `conversationId` is taken from the request; if blank a random UUID is generated.
2. The existing history is fetched and rendered into the **user** prompt
   (`buildUserPromptWithHistory`) — history is not passed as separate Spring AI messages.
3. The system prompt is produced by `buildSystemPrompt` through the `chat-system`
   template.
4. The model is invoked synchronously on `Schedulers.boundedElastic()`.
5. Both the user message and the assistant reply are appended to memory.
6. Non-domain exceptions are mapped to an `LLM_FAILURE` `SwBpmJsonApiException`
   (`src/main/java/com/nexusai/platform/exception/ErrorCode.java`).

DTOs (`src/main/java/com/nexusai/platform/dto/`):

- `ChatRequest` — validated input record (checklist below).
- `ChatResponse` — validated output record; `@JsonInclude(NON_NULL)`; nested
  `TokenUsage` and `ChatMessageSlim` records.
- `ConversationSummaryResponse` — conversation metadata.

`ChatRequest` constraints: `message` is `@NotBlank` and max 10 000 chars; `systemPrompt`
max 10 000 chars; `model` max 100 chars; `temperature` in `[0.0, 2.0]`; `maxTokens` in
`[1, 32000]`; `stream` defaults to `false`.

## API Specification

All `/api/v1/**` paths are `authenticated()` in
`src/main/java/com/nexusai/platform/security/SecurityConfig.java`. The two deprecated legacy
paths are `permitAll()`.

| Method | Path | Auth | Description |
| --- | --- | --- | --- |
| POST | `/api/v1/chat` | Authenticated | Send one message, receive one answer with usage/latency metadata. |
| POST | `/api/v1/chat/stream` | Authenticated | SSE streaming variant — see `[streaming feature](../streaming/README.md)`. |
| POST | `/api/v1/chat/conversation` | Authenticated | Create a new conversation. |
| GET | `/api/v1/chat/conversations/{conversationId}` | Authenticated | Fetch a conversation summary. |
| DELETE | `/api/v1/chat/conversations/{conversationId}` | Authenticated | Delete a conversation (204, idempotent). |
| POST | `/api/v1/chat/helloGemeni` | Permit-all (deprecated) | Legacy JSON chat; delegates to `GeminiService`. |
| POST | `/api/chat` | Permit-all (deprecated) | Legacy plain-text chat; delegates to `GeminiService`. |

### Request — `POST /api/v1/chat`

```json
{
  "message": "Explain Spring AI in one sentence.",
  "systemPrompt": "You are a concise technical assistant.",
  "conversationId": "3f1c9b2a-...",
  "model": "gemini-2.5-flash",
  "temperature": 0.3,
  "maxTokens": 512,
  "stream": false
}
```

Only `message` is required. `systemPrompt`, `conversationId`, `model`, `temperature`,
`maxTokens` and `stream` are optional.

### Response — `200 OK`

```json
{
  "answer": "Spring AI is an abstraction layer that brings a portable, Spring-idiomatic programming model to AI integrations.",
  "conversationId": "3f1c9b2a-...",
  "model": "gemini-2.5-flash",
  "latencyMs": 842,
  "usage": { "promptTokens": 18, "completionTokens": 26, "totalTokens": 44 }
}
```

Fields with `null` values are omitted (the DTO is annotated
`@JsonInclude(JsonInclude.Include.NON_NULL)`). The `history` field of `ChatResponse`
exists in the DTO but is not populated by `ChatServiceImpl` (it always passes `null`), so
it is never serialized in practice.

### Conversation endpoints

`POST /api/v1/chat/conversation` body:

```json
{ "title": "My new chat", "userIdNullable": "user-1" }
```

`200 OK` — `ConversationSummaryResponse`:

```json
{
  "id": "conv-new-id",
  "title": "Untitled",
  "messageCount": 0,
  "createdAt": "2026-11-08T09:00:00Z",
  "updatedAt": "2026-11-08T09:00:00Z"
}
```

Note the path is **singular** (`/conversation`) for create and **plural**
(`/conversations/{id}`) for get/delete — this matches the specification verbatim.

## Configuration

Values are defined in `src/main/resources/application.yml` under the `ai` prefix and bound
by `src/main/java/com/nexusai/platform/config/AiProperties.java`
(`@ConfigurationProperties(prefix = "ai")`), plus the Spring AI Google GenAI properties.

| Property | Env var | Default | Description |
| --- | --- | --- | --- |
| `ai.provider` | `AI_PROVIDER` | `google-genai` | Declared provider selector. |
| `ai.chat.model` | `AI_CHAT_MODEL` | *(empty)* | Model echoed back in `ChatResponse.model` when the request omits `model`. Empty by default. |
| `ai.chat.temperature` | `AI_CHAT_TEMPERATURE` | *(empty)* | Default temperature binding value (request-level value wins at call time). |
| `ai.chat.max-tokens` | `AI_CHAT_MAX_TOKENS` | *(empty)* | Default max tokens binding value. |
| `ai.chat.timeout-ms` | `AI_CHAT_TIMEOUT_MS` | `30000` | AI request timeout budget. |
| `ai.chat.max-tool-calls-per-request` | `AI_CHAT_MAX_TOOL_CALLS` | `10` | Tool-call budget (tools feature). |
| `spring.ai.google.genai.api-key` | `SPRING_AI_GOOGLE_GENAI_API_KEY` | *(empty)* | Gemini API key — never hardcode. |
| `spring.ai.google.genai.chat.options.model` | `SPRING_AI_GOOGLE_GENAI_CHAT_MODEL` | `gemini-2.5-flash` | Actual model used by the Google GenAI starter. |
| `spring.ai.google.genai.chat.options.temperature` | `SPRING_AI_GOOGLE_GENAI_CHAT_TEMPERATURE` | `0.7` | Model-default temperature. |

Rate limiting is applied to `/api/v1/chat` and `/api/v1/chat/stream` by
`src/main/java/com/nexusai/platform/rate_limit/RateLimitWebFilter.java`
(`rate-limit.chat.requests-per-minute`, env `RATE_LIMIT_CHAT`, default `60`).

> **Important:** request-level `model` is **not** propagated into the `ChatClient`
> options. `ChatServiceImpl.chatOptions(...)` only sets `temperature` and `maxTokens`;
> `modelOrDefault(...)` is used solely to populate the `model` field of the response.
> The effective model is therefore whatever `spring.ai.google.genai.chat.options.model`
> is configured to.

## Dependencies

From `build.gradle`:

| Dependency | Why |
| --- | --- |
| `org.springframework.boot:spring-boot-starter-webflux` | Reactive `@RestController` returning `Mono`/`Flux`. |
| `org.springframework.ai:spring-ai-starter-model-google-genai` | Provides the `ChatClient.Builder` and the Gemini/Google GenAI `ChatModel`. |
| `org.springframework.boot:spring-boot-starter-validation` | Jakarta Bean Validation on `ChatRequest`. |
| `org.springframework.boot:spring-boot-starter-security` | Protects `/api/v1/**`. |
| `org.projectlombok:lombok` (compileOnly) | `@RequiredArgsConstructor`, `@Slf4j`. |

## Usage

Basic chat (JWT bearer assumed for `/api/v1/**`):

```bash
curl -s -X POST http://localhost:8080/api/v1/chat \
  -H "Content-Type: application/json" \
  -H "Authorization: Bearer $TOKEN" \
  -d '{"message":"Explain Spring AI in one sentence."}'
```

Chat with a system prompt and conversation continuity:

```bash
curl -s -X POST http://localhost:8080/api/v1/chat \
  -H "Content-Type: application/json" \
  -H "Authorization: Bearer $TOKEN" \
  -d '{"message":"And how does it help with RAG?","conversationId":"3f1c9b2a-1234","systemPrompt":"Answer concisely."}'
```

Create / fetch / delete a conversation:

```bash
curl -s -X POST http://localhost:8080/api/v1/chat/conversation \
  -H "Content-Type: application/json" -H "Authorization: Bearer $TOKEN" \
  -d '{"title":"Demo","userIdNullable":"user-1"}'

curl -s http://localhost:8080/api/v1/chat/conversations/conv-new-id \
  -H "Authorization: Bearer $TOKEN"

curl -s -X DELETE http://localhost:8080/api/v1/chat/conversations/conv-new-id \
  -H "Authorization: Bearer $TOKEN" -o /dev/null -w "%{http_code}\n"
```

Deprecated legacy endpoint (no auth required):

```bash
curl -s -X POST http://localhost:8080/api/v1/chat/helloGemeni \
  -H "Content-Type: application/json" -d '{"message":"Hello"}'
```

## Testing

| Test class | Coverage |
| --- | --- |
| `src/test/java/com/nexusai/platform/controller/ChatControllerV1Test.java` | `POST /api/v1/chat` valid body → 200 with `answer`/`conversationId`/`model`/`usage.totalTokens`/`latencyMs`; empty message → 400 with `code=VALIDATION_ERROR`; missing body → 400; conversation create/get/delete; both deprecated legacy endpoints. Uses `WebTestClient` and a permissive test security chain. |
| `src/test/java/com/nexusai/platform/chat/ChatServiceTest.java` | Mocked `ChatService` contract: unknown conversation → `SwResourceNotFoundException` with `RESOURCE_NOT_FOUND`; delete is a no-op; create with/without body; `chat()` returns answer, usage and latency; `conversationId` preserved; `AiProperties.chat().model()` binds from YAML. |
| `src/test/java/com/nexusai/platform/dto/ChatRequestValidationTest.java` | Bean-validation constraints on `ChatRequest`. |

## Related

- Learning doc: `[docs/learning/01-chat.md](../../learning/01-chat.md)`
- `[streaming feature](../streaming/README.md)`
- `[memory feature](../memory/README.md)`
- `[prompt feature](../prompt/README.md)`
