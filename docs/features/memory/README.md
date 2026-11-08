# Memory — Feature Documentation

## Overview & Requirements

Conversation memory persists the message history of each conversation so that the LLM can
be given prior turns as context and so that conversations can be listed, inspected and
deleted. It satisfies **Section 10 — Conversation Memory** of the project specification,
which requires:

- A `memory/` module exposing a `ConversationMemoryService`.
- Support for conversation ID, message history, retrieval, message persistence,
  conversation deletion, expiration, and a maximum history size.
- Use of Redis "where appropriate".
- Prevention of unlimited conversation history.

The specification's example configuration uses `ai.memory.max-messages: 20` and a TTL.
The codebase implements `max-messages` and `ttl-seconds` (see the reconciliation note in
[Configuration](#configuration)).

## Implementation Details

| Class | Responsibility |
| --- | --- |
| `src/main/java/com/nexusai/platform/memory/ConversationMemoryService.java` | Port/interface: `getOrCreate`, `append`, `history`, `delete`, `list`, `getSummary`, `ttl`. |
| `src/main/java/com/nexusai/platform/memory/InMemoryConversationMemoryService.java` | Default backend. `@ConditionalOnProperty(name = "ai.memory.backend", havingValue = "in-memory", matchIfMissing = true)`. |
| `src/main/java/com/nexusai/platform/memory/RedisConversationMemoryService.java` | Redis backend. `@ConditionalOnProperty(name = "ai.memory.backend", havingValue = "redis")`. |
| `src/main/java/com/nexusai/platform/model/Conversation.java` | Metadata record: `id`, `title`, `userId`, `createdAt`, `updatedAt`, `messageCount`. |
| `src/main/java/com/nexusai/platform/model/ChatMessage.java` | Message record: `role`, `content`, `timestamp`. |
| `src/main/java/com/nexusai/platform/model/ChatRole.java` | Enum: `SYSTEM`, `USER`, `ASSISTANT`, `TOOL`. |
| `src/main/java/com/nexusai/platform/config/MemoryProperties.java` | `@ConfigurationProperties(prefix = "ai.memory")` binding `maxMessages` and `ttlSeconds`. |

`ChatServiceImpl` is the only writer in the chat path: it appends a `USER` message and an
`ASSISTANT` message after each completed (streamed or non-streamed) turn.

### Backend selection

The backend is chosen at startup by the `ai.memory.backend` property:

- unset or `in-memory` → `InMemoryConversationMemoryService`
- `redis` → `RedisConversationMemoryService`

Both expose identical behaviour through the interface, so business logic never depends on
the backing store.

### In-memory implementation

- State lives in two `ConcurrentHashMap`s: `messages` (`Deque<ChatMessage>`) and
  `metadata` (`Conversation`).
- `append(...)` trims from the head with `pollFirst()` until `size < maxMessages`, so the
  window is bounded at `maxMessages`.
- `history(id, limit)` returns the last `limit` messages (or all when `limit <= 0`).
- `list(userId, limit, offset)` filters by user, sorts by `updatedAt` descending and pages.
- `ttl(...)` **reports** the configured seconds but the in-memory backend does **not**
  actually expire entries — expiration is only enforced by Redis.

### Redis implementation

- Keys are namespaced: metadata `ai:memory:meta:{id}`, messages `ai:memory:messages:{id}`.
- Messages are a Redis list; `append(...)` uses `rightPush` then `trim` to keep only the
  last `maxMessages` entries.
- TTL is applied via `expire` on both keys when `ttlSeconds > 0`
  (`applyTtl(...)`); zero/negative disables expiry.
- Data is stored through a `ReactiveRedisTemplate<String, Object>`.

```mermaid
flowchart LR
    Chat[ChatServiceImpl] --> Port[ConversationMemoryService]
    Port --> InMem[InMemoryConversationMemoryService]
    Port --> Redis[RedisConversationMemoryService]
    Redis --> R[(Redis)]
```

## API Specification

Memory has no dedicated controller. It is surfaced through the conversation endpoints on
`ChatController` (`src/main/java/com/nexusai/platform/controller/ChatController.java`). The
`list(...)` and `ttl(...)` methods are **not** currently exposed over HTTP.

| Method | Path | Auth | Description |
| --- | --- | --- | --- |
| POST | `/api/v1/chat/conversation` | Authenticated | Create a conversation; returns `ConversationSummaryResponse`. |
| GET | `/api/v1/chat/conversations/{conversationId}` | Authenticated | Retrieve a conversation summary; `404` `RESOURCE_NOT_FOUND` if absent. |
| DELETE | `/api/v1/chat/conversations/{conversationId}` | Authenticated | Delete the conversation's metadata and history (204). |

`conversationId` is also an optional field on `POST /api/v1/chat` and
`POST /api/v1/chat/stream` (see the `[chat feature](../chat/README.md)`), where providing
it continues an existing conversation and omitting it starts a new, server-generated one.

### Create conversation

```json
{ "title": "My new chat", "userIdNullable": "user-1" }
```

`200 OK`:

```json
{
  "id": "conv-new-id",
  "title": "Untitled",
  "messageCount": 0,
  "createdAt": "2026-11-08T09:00:00Z",
  "updatedAt": "2026-11-08T09:00:00Z"
}
```

`src/main/java/com/nexusai/platform/dto/ConversationSummaryResponse.java` is the response
record. Note that `Conversation`'s canonical constructor rewrites a `null` title to
`"Untitled"`, which is why created conversations report `"Untitled"` regardless of the
requested title.

### Get / delete

```bash
GET    /api/v1/chat/conversations/conv-new-id    -> 200 ConversationSummaryResponse | 404
DELETE /api/v1/chat/conversations/conv-new-id    -> 204 No Content
```

## Configuration

Bound by `src/main/java/com/nexusai/platform/config/MemoryProperties.java`
(`@ConfigurationProperties(prefix = "ai.memory")`) from `application.yml`.

| Property | Env var | Default | Description |
| --- | --- | --- | --- |
| `ai.memory.max-messages` | `AI_MEMORY_MAX_MESSAGES` | `20` | Maximum retained messages per conversation (window size). |
| `ai.memory.ttl-seconds` | `AI_MEMORY_TTL_SECONDS` | `3600` (`7200` in `local`) | TTL applied to Redis keys. |
| `ai.memory.backend` | *(none in YAML)* | `in-memory` (via `matchIfMissing`) | Selects `in-memory` or `redis`. |
| `spring.data.redis.host` | `REDIS_HOST` | `localhost` | Redis host for the Redis backend. |
| `spring.data.redis.port` | `REDIS_PORT` | `6379` | Redis port (`16379` in `test`). |
| `spring.data.redis.password` | `REDIS_PASSWORD` | *(empty)* | Redis password. |

> **Spec/code reconciliation.** Specification §10 shows the TTL property as
> `ai.memory.ttl: 3600`, but the implementation binds `ai.memory.ttl-seconds`
> (`MemoryProperties.java` line 8; `application.yml` line 186). Use `ttl-seconds`.

## Dependencies

From `build.gradle`:

| Dependency | Why |
| --- | --- |
| `org.springframework.boot:spring-boot-starter-data-redis-reactive` | Provides `ReactiveRedisTemplate` for `RedisConversationMemoryService`. |
| `org.springframework.boot:spring-boot-starter-webflux` | Reactive `Mono`/`Flux` types across the memory interface. |
| `org.springframework.boot:spring-boot-autoconfigure` (conditional annotations) | `@ConditionalOnProperty` backend selection. |

## Usage

Continue an existing conversation (history is replayed into the prompt):

```bash
curl -s -X POST http://localhost:8080/api/v1/chat \
  -H "Content-Type: application/json" -H "Authorization: Bearer $TOKEN" \
  -d '{"message":"What did I just ask?","conversationId":"conv-new-id"}'
```

Inspect and delete:

```bash
curl -s http://localhost:8080/api/v1/chat/conversations/conv-new-id \
  -H "Authorization: Bearer $TOKEN"

curl -s -X DELETE http://localhost:8080/api/v1/chat/conversations/conv-new-id \
  -H "Authorization: Bearer $TOKEN" -o /dev/null -w "%{http_code}\n"
```

To enable the Redis backend:

```bash
AI_MEMORY_BACKEND=redis REDIS_HOST=localhost REDIS_PORT=6379 ./gradlew bootRun
```

(`ai.memory.backend` is not wired to an environment-variable placeholder in
`application.yml`, so set it via the standard Spring property override, e.g.
`SPRING_APPLICATION_JSON` or `--ai.memory.backend=redis`.)

## Testing

| Test class | Coverage |
| --- | --- |
| `src/test/java/com/nexusai/platform/memory/InMemoryConversationMemoryServiceTest.java` | `getOrCreate`; bounded history at `maxMessages` (15 appends → 10 kept, first is `msg-6`); `history` limit; `delete` clears history; `list` filtering + sorting + pagination; `getSummary` known/unknown; unknown-id history is empty; `ttl` returns configured value. |
| `src/test/java/com/nexusai/platform/controller/ChatControllerV1Test.java` | Conversation create/get/delete over HTTP. |
| `src/test/java/com/nexusai/platform/model/ChatMessageModelTest.java` | `ChatMessage` / role model behaviour. |

## Related

- Learning doc: `[docs/learning/03-memory.md](../../learning/03-memory.md)`
- `[chat feature](../chat/README.md)`
- `[docs/adr/ADR-007-Chat-memory-strategy.md](../../adr/ADR-007-Chat-memory-strategy.md)`
