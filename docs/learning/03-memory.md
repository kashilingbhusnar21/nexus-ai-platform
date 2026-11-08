# Memory

This tutorial covers conversation memory: how prior turns are stored, bounded and replayed
into the model prompt. For the full API/configuration reference see the
[`memory` feature doc](../../features/memory/README.md).

## Concepts

An LLM is stateless — it only knows what you put in the current prompt. To let a user have a
back-and-forth conversation, the application must:

1. **Persist** each turn (user message + assistant reply), keyed by a conversation ID.
2. **Retrieve** recent turns and include them as context on the next request.
3. **Bound** the history so the prompt (and the backing store) cannot grow without limit.
4. **Expire / delete** conversations that are finished.

The reference platform models this behind a single port:
`src/main/java/com/nexusai/platform/memory/ConversationMemoryService.java`.

```java
public interface ConversationMemoryService {
    Mono<Conversation> getOrCreate(String conversationId, String userIdNullable);
    Mono<Void> append(String conversationId, ChatMessage message);
    Mono<List<ChatMessage>> history(String conversationId, int limit);
    Mono<Void> delete(String conversationId);
    Flux<ConversationSummaryResponse> list(String userIdNullable, int limit, int offset);
    Mono<ConversationSummaryResponse> getSummary(String conversationId);
    Mono<Long> ttl(String conversationId);
}
```

## How it works in this codebase

Two implementations satisfy the port, selected by the `ai.memory.backend` property:

| `ai.memory.backend` | Bean | Storage |
| --- | --- | --- |
| *(unset)* / `in-memory` | `InMemoryConversationMemoryService` | `ConcurrentHashMap` + `ArrayDeque` in the JVM |
| `redis` | `RedisConversationMemoryService` | Redis list + string keys |

Selection is via `@ConditionalOnProperty`:

```java
@Service
@ConditionalOnProperty(name = "ai.memory.backend", havingValue = "in-memory", matchIfMissing = true)
public class InMemoryConversationMemoryService implements ConversationMemoryService { ... }
```

The message model is `src/main/java/com/nexusai/platform/model/ChatMessage.java`
(`role`, `content`, `timestamp`) with `ChatRole` (`SYSTEM`, `USER`, `ASSISTANT`, `TOOL`).
Conversation metadata is `src/main/java/com/nexusai/platform/model/Conversation.java`.

`ChatServiceImpl` appends a `USER` and an `ASSISTANT` `ChatMessage` after every completed
turn. On the next call it fetches history and folds it into the prompt via
`buildUserPromptWithHistory(...)`.

### Bounding the window

Both backends trim to `ai.memory.max-messages` (default `20`):

- In-memory: `while (deque.size() >= maxMessages) deque.pollFirst();` before `addLast`.
- Redis: `rightPush` then `LTRIM` keeping only the last `maxMessages` entries.

### Expiration

- Redis: keys carry a TTL (`ai.memory.ttl-seconds`, default `3600`) applied with `expire`.
- In-memory: `ttl(...)` **returns** the configured value but does not evict anything — the
  JVM map lives until restart. This is a known behavioural difference between backends.

### Redis key layout

```
ai:memory:meta:{conversationId}      -> Conversation (metadata)
ai:memory:messages:{conversationId}  -> Redis list of ChatMessage
```

## Example

```bash
# Turn 1 — starts a conversation, server returns a generated id
curl -s -X POST http://localhost:8080/api/v1/chat \
  -H "Content-Type: application/json" -H "Authorization: Bearer $TOKEN" \
  -d '{"message":"My favourite colour is teal."}'
# => { "answer":"...", "conversationId":"b7c1..." }

# Turn 2 — reuse the id so history is replayed
curl -s -X POST http://localhost:8080/api/v1/chat \
  -H "Content-Type: application/json" -H "Authorization: Bearer $TOKEN" \
  -d '{"message":"What is my favourite colour?","conversationId":"b7c1..."}'
# => the model can answer "teal" because the history was included

# Inspect and delete
curl -s http://localhost:8080/api/v1/chat/conversations/b7c1... -H "Authorization: Bearer $TOKEN"
curl -s -X DELETE http://localhost:8080/api/v1/chat/conversations/b7c1... -H "Authorization: Bearer $TOKEN"
```

## Common pitfalls

- **`ttl-seconds`, not `ttl`.** The specification's example shows `ai.memory.ttl`, but the
  implementation binds `ai.memory.ttl-seconds` (`MemoryProperties.java`). Using `ttl` has no
  effect.
- **In-memory does not expire.** Only Redis enforces TTL. On the in-memory backend a
  conversation lives for the process lifetime unless deleted.
- **History is a flat string, not a message list.** `buildUserPromptWithHistory(...)`
  renders history as text, so roles are not conveyed to the model as distinct messages.
- **`max-messages` counts individual messages,** not turns — a single exchange adds two
  entries (USER + ASSISTANT).
- **`list(...)` is not exposed over HTTP.** There is no REST endpoint for listing
  conversations; only create/get/delete are wired in `ChatController`.
- **Concurrent appends.** The in-memory backend synchronises on each deque; the Redis list
  is not transactional across concurrent writers, but the trim keeps the window bounded
  regardless.
