# Streaming

This tutorial explains how the reference platform streams model output token-by-token over
Server-Sent Events (SSE). For the full endpoint contract see the
[`streaming` feature doc](../../features/streaming/README.md).

## Concepts

A non-streaming chat call blocks until the model has produced the entire answer. SSE
streaming instead keeps the HTTP response open and pushes the answer in many small events,
so the user sees progress immediately.

In Spring WebFlux, a handler that returns `Flux<ServerSentEvent<T>>` produces an SSE
response. Spring AI exposes a streaming variant of the client:

```java
chatClientBuilder.build()
    .prompt()
    .user("...")
    .stream()      // instead of .call()
    .content();    // Flux<String> of deltas
```

The specification (Section 9) requires that the endpoint must **not** wait for the complete
model response before sending data — `Flux`/`Flux<String>` satisfies this naturally.

## How it works in this codebase

The endpoint is `POST /api/v1/chat/stream` in
`src/main/java/com/nexusai/platform/controller/ChatController.java`. The service method
`ChatServiceImpl.stream(...)`:

1. resolves/creates the conversation and loads history (same as the non-streaming path),
2. calls `spec.stream().content()` on `Schedulers.boundedElastic()`,
3. wraps each delta into a `StreamingChunkResponse` with a monotonically increasing
   `sequence` (an `AtomicLong`), appending to a `StringBuilder` accumulator,
4. after the stream ends, emits a final chunk `done = true`, `finishReason = "stop"`,
5. persists the complete user + assistant turn to `ConversationMemoryService`.

The controller then maps each chunk to an SSE event named `chunk` (with `id` = sequence)
and appends a terminal `done` event:

```java
return chatService.stream(req)
        .map(chunk -> ServerSentEvent.builder(chunk)
                .event("chunk").id(String.valueOf(chunk.sequence())).build())
        .concatWithValues(ServerSentEvent.<StreamingChunkResponse>builder().event("done").build());
```

## Example

```bash
curl -N -X POST http://localhost:8080/api/v1/chat/stream \
  -H "Content-Type: application/json" \
  -H "Accept: text/event-stream" \
  -H "Authorization: Bearer $TOKEN" \
  -d '{"message":"Write a haiku about Spring."}'
```

```
event: chunk
id: 1
data: {"conversationId":"conv-1","sequence":1,"delta":"Spring ","done":false,"finishReason":null}

event: chunk
id: 2
data: {"conversationId":"conv-1","sequence":2,"delta":"boots ...","done":false,"finishReason":null}

event: chunk
id: 3
data: {"conversationId":"conv-1","sequence":3,"delta":"","done":true,"finishReason":"stop"}

event: done
```

## The non-AI SSE demo

`src/main/java/com/nexusai/platform/controller/StreamingController.java` exposes
`GET /api/stream/posts`, which returns `Flux<Post>` from
`src/main/java/com/nexusai/platform/service/PostService.java`. `PostService` fetches posts with
`WebClient.bodyToFlux(Post.class)` and paces them with `delayElements(Duration.ofMillis(200))`.
It is a minimal WebFlux streaming illustration and is unrelated to the LLM.

## Common pitfalls

- **Two termination signals.** The service emits a final `chunk` with `done = true`, *and*
  the controller appends a separate `done` event with empty data. Treat the `done` event as
  end-of-stream (or check `done`).
- **Don't set a short server idle timeout.** SSE responses are long-lived; the Netty
  `idle-timeout` (`SERVER_NETTY_IDLE_TIMEOUT`, default `60s`) governs how long an idle
  connection survives.
- **`stream: true` is not required.** The endpoint streams regardless of the `stream` flag
  in the request body — the flag is not consulted on this path.
- **Persistence happens after completion.** Nothing is written to memory until the whole
  stream finishes; a client disconnect before completion means the turn is not persisted.
- **Client disconnect cancels the pipeline.** When the client disconnects, Reactor cancels
  the subscription and the model stream stops being pulled. There is no custom cancellation
  hook.
- **Use `curl -N`** to disable client-side buffering, otherwise the events appear all at
  once.
