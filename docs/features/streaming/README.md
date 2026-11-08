# Streaming — Feature Documentation

## Overview & Requirements

The streaming feature delivers model output progressively to the client using
Server-Sent Events (SSE) instead of waiting for the complete answer. This satisfies
**Section 9 — Streaming Chat** of the project specification, which requires:

- An SSE endpoint `POST /api/v1/chat/stream`.
- Progressive token/chunk delivery.
- The API must **not** wait for the complete model response before sending data.
- Handling of errors, timeout, client disconnect, and cancellation.

A second, unrelated endpoint (`GET /api/stream/posts`) demonstrates raw reactive
streaming of plain data objects and is used as a WebFlux/SSE teaching example.

## Implementation Details

| Class | Responsibility |
| --- | --- |
| `src/main/java/com/nexusai/platform/controller/ChatController.java` | `streamV1(...)` maps the `Flux<StreamingChunkResponse>` from `ChatService.stream(...)` into SSE `ServerSentEvent` objects. |
| `src/main/java/com/nexusai/platform/chat/ChatServiceImpl.java` | `stream(...)` calls `ChatClient...stream().content()`, accumulates deltas, and persists the completed turn. |
| `src/main/java/com/nexusai/platform/dto/StreamingChunkResponse.java` | Wire DTO: `conversationId`, `sequence`, `delta`, `done`, `finishReason`. |
| `src/main/java/com/nexusai/platform/controller/StreamingController.java` | Demo controller at `/api/stream/posts` returning `Flux<Post>`. |
| `src/main/java/com/nexusai/platform/service/PostService.java` | Fetches posts via `WebClient` and paces them with `delayElements(200ms)`. |

### AI streaming flow (`POST /api/v1/chat/stream`)

```mermaid
sequenceDiagram
    participant Client
    participant ChatController
    participant ChatServiceImpl
    participant Memory as ConversationMemoryService
    participant LLM as ChatClient.stream()

    Client->>ChatController: POST /api/v1/chat/stream {message}
    ChatController->>ChatServiceImpl: stream(ChatRequest)
    ChatServiceImpl->>Memory: getOrCreate(id) + history(id)
    ChatServiceImpl->>LLM: prompt().system(...).user(...).stream().content()
    loop per token chunk
        LLM-->>ChatServiceImpl: delta
        ChatServiceImpl-->>ChatController: StreamingChunkResponse(seq, delta, done=false)
        ChatController-->>Client: event: chunk  id: <seq>
    end
    LLM-->>ChatServiceImpl: complete
    ChatServiceImpl-->>ChatController: StreamingChunkResponse(done=true, finishReason="stop")
    ChatController-->>Client: event: chunk (final, done=true)
    ChatController-->>Client: event: done (empty data)
    ChatServiceImpl->>Memory: append(USER), append(ASSISTANT) [after stream completes]
```

Key behaviours in `ChatServiceImpl.stream(...)`:

1. The same prompt assembly as the non-streaming path (system template + history in the
   user prompt).
2. `spec.stream().content()` yields incremental text deltas, mapped by
   `streamModel(...)` into `StreamingChunkResponse` with an incrementing `sequence`.
3. The accumulated content is persisted as one USER turn and one ASSISTANT turn once the
   stream terminates (`persistStreamedTurn(...)`).
4. Errors are surfaced as an `LLM_FAILURE` `SwBpmJsonApiException`.

The controller wraps each chunk in an SSE event named `chunk` with `id` set to the
chunk's `sequence`, then appends a terminal event named `done` with no data:

```java
return chatService.stream(req)
        .map(chunk -> ServerSentEvent.builder(chunk)
                .event("chunk")
                .id(String.valueOf(chunk.sequence()))
                .build())
        .concatWithValues(ServerSentEvent.<StreamingChunkResponse>builder().event("done").build());
```

> **Two termination signals.** The service emits a final `StreamingChunkResponse` with
> `done = true` and `finishReason = "stop"` as the last `chunk` event, **and** the
> controller appends a separate `done` event with empty data. Clients should treat the
> `done` event (or `done=true`) as end-of-stream.

Cancellation / client disconnect is handled by the reactive contract: when the HTTP client
disconnects, the reactive pipeline is cancelled and no further model chunks are pulled.
There is no custom `onCancel` handler.

## API Specification

| Method | Path | Auth | Description |
| --- | --- | --- | --- |
| POST | `/api/v1/chat/stream` | Authenticated | SSE stream of model output as `chunk` events plus a terminal `done` event. |
| GET | `/api/stream/posts` | Authenticated | SSE stream of `Post` objects (SSE demo, not AI). |

Both are under `authenticated()` in
`src/main/java/com/nexusai/platform/security/SecurityConfig.java` (`/api/v1/**` and the
catch-all `anyExchange()`).

### Request — `POST /api/v1/chat/stream`

```json
{ "message": "Write a haiku about Spring.", "stream": true }
```

The body is a normal `src/main/java/com/nexusai/platform/dto/ChatRequest.java`. `stream` is not
required to be `true` for this endpoint — the streaming behaviour is determined by the
endpoint, not the flag.

### Response — `200 OK`, `text/event-stream`

```
event: chunk
id: 1
data: {"conversationId":"conv-1","sequence":1,"delta":"Spring ","done":false,"finishReason":null}

event: chunk
id: 2
data: {"conversationId":"conv-1","sequence":2,"delta":"boots ","done":false,"finishReason":null}

event: chunk
id: 3
data: {"conversationId":"conv-1","sequence":3,"delta":"","done":true,"finishReason":"stop"}

event: done

```

The `data` payload is `src/main/java/com/nexusai/platform/dto/StreamingChunkResponse.java`:

```json
{
  "conversationId": "conv-1",
  "sequence": 2,
  "delta": "boots ",
  "done": false,
  "finishReason": null
}
```

## Configuration

| Property | Env var | Default | Description |
| --- | --- | --- | --- |
| `rate-limit.chat.requests-per-minute` | `RATE_LIMIT_CHAT` | `60` | Rate limit for `/api/v1/chat` and `/api/v1/chat/stream` (bucket `CHAT`). |
| `server.netty.connection-timeout` | `SERVER_NETTY_CONNECT_TIMEOUT` | `30s` | Netty connection timeout. |
| `server.netty.idle-timeout` | `SERVER_NETTY_IDLE_TIMEOUT` | `60s` | Netty idle timeout governing long-lived SSE connections. |
| `ai.chat.timeout-ms` | `AI_CHAT_TIMEOUT_MS` | `30000` | AI request timeout budget. |
| `server.shutdown` | — | `graceful` | Graceful shutdown so in-flight streams drain. |

## Dependencies

From `build.gradle`:

| Dependency | Why |
| --- | --- |
| `org.springframework.boot:spring-boot-starter-webflux` | Reactive web server (Netty) and SSE support. |
| `io.projectreactor:reactor-core` (via WebFlux) | `Flux`/`Mono` streaming primitives. |
| `org.springframework.ai:spring-ai-starter-model-google-genai` | Streaming model client (`ChatClient.stream()`). |
| `io.projectreactor:reactor-test` (testImplementation) | `StepVerifier`-based stream assertions. |

## Usage

Stream with `curl` (note `-N` to disable buffering):

```bash
curl -N -X POST http://localhost:8080/api/v1/chat/stream \
  -H "Content-Type: application/json" \
  -H "Accept: text/event-stream" \
  -H "Authorization: Bearer $TOKEN" \
  -d '{"message":"Write a haiku about Spring."}'
```

Demo posts stream:

```bash
curl -N http://localhost:8080/api/stream/posts -H "Authorization: Bearer $TOKEN"
```

## Testing

| Test class | Coverage |
| --- | --- |
| `src/test/java/com/nexusai/platform/controller/ChatControllerV1Test.java` | `postV1ChatStreamReturnsChunkAndDoneEvents`: asserts `200 OK`, `text/event-stream`, and at least three `chunk` events plus a `done` event. |
| `src/test/java/com/nexusai/platform/chat/ChatServiceTest.java` | `streamEmitsChunksAndDone`: verifies exactly three content chunks and one terminal chunk with `finishReason = "stop"`. |

## Related

- Learning doc: `[docs/learning/02-streaming.md](../../learning/02-streaming.md)`
- `[chat feature](../chat/README.md)`
