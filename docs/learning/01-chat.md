# Chat

This tutorial walks through how the reference platform implements a basic LLM chat
endpoint with Spring AI, using the real classes in this codebase. For the full API and
configuration reference see the [`chat` feature doc](../../features/chat/README.md).

## Concepts

A chat request is a single exchange with a large language model (LLM). The three building
blocks are:

- **System prompt** — instructions that set the model's role/behaviour for the whole
  exchange.
- **User message** — the actual question or instruction.
- **Conversation context** — prior messages, so the model remembers what was said.

Spring AI wraps model access behind `ChatClient`. You build a client from an injected
`ChatClient.Builder`, then express a request as a fluent prompt:

```java
chatClientBuilder.build()
    .prompt()
    .system(systemPrompt)
    .user(userPrompt)
    .call()
    .chatResponse();
```

The `call()` / `chatResponse()` methods return a Spring AI `ChatResponse`, whose
`getResult().getOutput().getText()` is the answer and whose `getMetadata().getUsage()`
carries token counts.

## How it works in this codebase

The flow is:

```
ChatController  ->  ChatService  ->  ChatServiceImpl  ->  ChatClient (Google GenAI)
                                        |                    |
                                        v                    v
                                ConversationMemoryService   PromptResourceService
```

- `src/main/java/com/nexusai/platform/controller/ChatController.java` exposes
  `POST /api/v1/chat` and returns a `Mono<ResponseEntity<ChatResponse>>`. It contains no
  business logic.
- `src/main/java/com/nexusai/platform/chat/ChatService.java` is the domain interface.
- `src/main/java/com/nexusai/platform/chat/ChatServiceImpl.java` does the work:
  1. resolves/creates the conversation via `ConversationMemoryService`,
  2. fetches history and folds it into the **user** prompt,
  3. builds the system prompt from the `chat-system` template,
  4. calls the model on a bounded-elastic scheduler,
  5. appends the user and assistant turns to memory,
  6. maps the result into the `ChatResponse` DTO.
- `src/main/java/com/nexusai/platform/dto/ChatRequest.java` and `ChatResponse.java` are the
  request/response records — Spring AI types never cross the HTTP boundary.

## Example

Request:

```bash
curl -s -X POST http://localhost:8080/api/v1/chat \
  -H "Content-Type: application/json" \
  -H "Authorization: Bearer $TOKEN" \
  -d '{"message":"Explain Spring AI in one sentence."}'
```

Response:

```json
{
  "answer": "Spring AI is an abstraction layer that brings a portable, Spring-idiomatic programming model to AI integrations.",
  "conversationId": "3f1c9b2a-...",
  "model": "gemini-2.5-flash",
  "latencyMs": 842,
  "usage": { "promptTokens": 18, "completionTokens": 26, "totalTokens": 44 }
}
```

## Common pitfalls

- **Request-level `model` is not honoured.** `ChatServiceImpl.chatOptions(...)` only applies
  `temperature` and `maxTokens`. The `model` field is used solely to fill
  `ChatResponse.model`. The effective model comes from
  `spring.ai.google.genai.chat.options.model`.
- **History is not sent as structured messages.** `buildUserPromptWithHistory(...)`
  flattens history into a single string (`USER: ...\nASSISTANT: ...`). This keeps the code
  simple but does not use Spring AI's native message list, and can grow the prompt quickly —
  which is why memory is bounded.
- **`ChatResponse.history` is never populated.** The DTO declares it, but
  `ChatServiceImpl` always passes `null`, so it disappears from JSON (`@JsonInclude(NON_NULL)`).
- **Errors are wrapped.** A non-domain exception is mapped to an `LLM_FAILURE`
  `SwBpmJsonApiException`; the global handler turns it into a consistent error body.
- **Validation runs first.** `message` is `@NotBlank` and capped at 10 000 characters;
  a blank message returns `400` with `code = VALIDATION_ERROR`.
