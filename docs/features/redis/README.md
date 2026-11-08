# Redis — Feature Documentation

## Overview & Requirements

Redis (specifically **Redis Stack**, which bundles the RediSearch / RedisJSON modules) is the shared
infrastructure component backing several platform capabilities. It is deliberately used through typed
Spring abstractions so no domain class talks to Jedis/Lettuce directly except the vector-store adapter.

PROJECT_SPEC §17 requires Redis for vector storage, similarity search, chat memory, caching and
optional distributed rate limiting, configurable via environment variables and provided through Docker
Compose.

Concrete usage in this codebase:

| Capability | Status | Implementation |
|------------|--------|----------------|
| Vector storage / similarity search | Implemented | `RedisSemanticSearchService` (RediSearch), enabled by `vectorstore.redis.enabled=true`. |
| Chat / conversation memory | Implemented | `RedisConversationMemoryService`, enabled by `ai.memory.backend=redis`. |
| Caching | Wired, not yet consumed | `RedisCacheConfig` defines the cache manager; no `@Cacheable` methods exist yet. |
| Distributed rate limiting | **Not Redis-backed** | `RateLimitService` uses an in-process sliding window (`ConcurrentHashMap`). |

## Implementation Details

| Class | Responsibility |
|-------|----------------|
| `config/RedisConfig` | Declares a `ReactiveRedisTemplate<String, Object>` with `StringRedisSerializer` keys and `GenericJackson2JsonRedisSerializer` values (used by memory). |
| `config/RedisCacheConfig` | Declares a `RedisCacheConfiguration` (10-minute entry TTL, JSON values, no null caching) and a `RedisCacheManagerBuilderCustomizer` that makes the manager transaction-aware. |
| `memory/RedisConversationMemoryService` | Persists conversation metadata and message lists; enforces a max-messages bound via `LTRIM` and a TTL. |
| `vectorstore/RedisSemanticSearchService` | Builds its own `RedisClient` (Jedis) and Spring AI `RedisVectorStore`; performs similarity search with optional tenant filtering. |

Conversation memory details (`src/main/java/com/nexusai/platform/memory/RedisConversationMemoryService.java`):

- Key layout: metadata under `ai:memory:meta:<id>`, messages under `ai:memory:messages:<id>`.
- Metadata is stored as a `Conversation` value object; messages are pushed onto a Redis list with
  `rightPush` and trimmed to `maxMessages` (default 20) with `opsForList().trim(...)`.
- TTL (`ai.memory.ttl-seconds`, default 3600) is applied with `expire` on every write.
- `getOrCreate` creates a conversation on a cache miss; `list` scans `ai:memory:meta:*`.
- `history` returns the last `limit` messages, or all when `limit <= 0`, and degrades to an empty list
  on error.

```mermaid
flowchart LR
    CTL[ChatController] --> MEM[ConversationMemoryService]
    MEM --> RIM[RedisConversationMemoryService]
    RIM --> RT[ReactiveRedisTemplate]
    RT --> RD[(Redis Stack)]
    VS[RedisSemanticSearchService] --> RV[Spring AI RedisVectorStore]
    RV --> RD
    CACHE[RedisCacheConfig] -. cache manager .-> RD
```

## API Specification

Redis exposes no REST API of its own; it is reached indirectly through the chat/memory endpoints
(`/api/v1/chat/conversation`, `/api/v1/chat/conversations/{conversationId}`) and the vector-store
endpoints (`/api/v1/embeddings/vector-store/**`). Conversation memory endpoints are documented with
the chat feature; the vector-store endpoints are documented in the
[vector store feature](../vectorstore/README.md).

The connection is configured under the standard Spring Boot key `spring.data.redis.*`
(`src/main/resources/application.yml`).

## Configuration

`spring.data.redis.*` connection pool (application.yml):

| Property | Env var | Default | Description |
|----------|---------|---------|-------------|
| `spring.data.redis.host` | `REDIS_HOST` | `localhost` | Redis host. |
| `spring.data.redis.port` | `REDIS_PORT` | `6379` | Redis port. |
| `spring.data.redis.password` | `REDIS_PASSWORD` | (empty) | Redis password. |
| `spring.data.redis.client-type` | — | `lettuce` | Reactive client type. |
| `spring.data.redis.connect-timeout` | `REDIS_CONNECT_TIMEOUT` | `3s` | Connect timeout. |
| `spring.data.redis.timeout` | `REDIS_TIMEOUT` | `2s` | Command timeout. |
| `spring.data.redis.lettuce.pool.enabled` | — | `true` | Enable the Lettuce pool. |
| `spring.data.redis.lettuce.pool.max-active` | `REDIS_POOL_MAX_ACTIVE` | `32` | Max active connections. |
| `spring.data.redis.lettuce.pool.max-idle` | `REDIS_POOL_MAX_IDLE` | `16` | Max idle connections. |
| `spring.data.redis.lettuce.pool.min-idle` | `REDIS_POOL_MIN_IDLE` | `4` | Min idle connections. |
| `spring.data.redis.lettuce.pool.max-wait` | `REDIS_POOL_MAX_WAIT` | `2s` | Max wait for a pooled connection. |
| `spring.data.redis.lettuce.shutdown-timeout` | `REDIS_SHUTDOWN_TIMEOUT` | `100ms` | Shutdown timeout. |

Conversation memory (`MemoryProperties`, prefix `ai.memory`):

| Property | Env var | Default | Description |
|----------|---------|---------|-------------|
| `ai.memory.backend` | — | `in-memory` (matchIfMissing) | Set to `redis` to activate `RedisConversationMemoryService`. |
| `ai.memory.max-messages` | `AI_MEMORY_MAX_MESSAGES` | `20` | Max messages retained per conversation. |
| `ai.memory.ttl-seconds` | `AI_MEMORY_TTL_SECONDS` | `3600` local / `7200` local profile override | Conversation TTL applied on every write. |

Vector-store connection (`VectorStoreProperties`, prefix `vectorstore.redis`) is listed in the
[vector store feature](../vectorstore/README.md). Profiles `local`, `docker` and `test` exclude
`RedisVectorStoreAutoConfiguration`.

## Dependencies

From `build.gradle`:

- `org.springframework.boot:spring-boot-starter-data-redis-reactive` — reactive Lettuce client,
  `ReactiveRedisTemplate`, Redis cache auto-configuration. Used for memory and cache.
- `org.springframework.boot:spring-boot-starter-cache` — `@EnableCaching` support (enabled on
  `NexusAiApplication`).
- `org.springframework.ai:spring-ai-starter-vector-store-redis` — RediSearch vector store (also brings
  Jedis for the dedicated vector client).
- `org.testcontainers:junit-jupiter` (test scope) — hosts a real Redis Stack container for integration
  tests.

## Usage

Start the Redis Stack container:

```bash
docker compose up -d redis
```

Run with the Redis memory backend and the Redis vector store:

```bash
AI_MEMORY_BACKEND=redis VECTORSTORE_REDIS_ENABLED=true java -jar app.jar
```

Inspect the keys created by memory and the vector store:

```bash
redis-cli KEYS "ai:memory:*"
redis-cli KEYS "spring-ai-doc:*"
redis-cli TTL "ai:memory:meta:<conversationId>"
redis-cli MODULE LIST    # should list 'search' (RediSearch) on Redis Stack
```

The `docker-compose.yml` ships `redis/redis-stack-server:7.4.0-v1` with persistence
(`--appendonly yes --save 60 1000`) and a `redis-cli ping` healthcheck.

## Testing

| Test class | Coverage |
|------------|----------|
| `src/test/java/com/nexusai/platform/vectorstore/RedisSemanticSearchServiceTest.java` | Redis Stack via Testcontainers (`redis/redis-stack-server:7.4.0-v1`): indexing, ranking, tenant filter. |
| `src/test/java/com/nexusai/platform/config/TestcontainersRedisConfig.java` | Reusable `@TestConfiguration` container helper exposing `redisHost()` / `redisPort()`. |
| `src/test/java/com/nexusai/platform/vectorstore/InMemorySemanticSearchServiceTest.java` | The default (non-Redis) vector path. |

Note: `RedisConversationMemoryService` has no dedicated test class in the current tree; memory behavior
is covered for the in-memory implementation by
`src/test/java/com/nexusai/platform/memory/InMemoryConversationMemoryServiceTest.java`.

## Related

- Learning doc: [`docs/learning/09-redis.md`](../../learning/09-redis.md)
- Vector store feature: [`docs/features/vectorstore/README.md`](../vectorstore/README.md)
- ADR: [`docs/adr/ADR-002-Redis-as-initial-vector-store.md`](../../adr/ADR-002-Redis-as-initial-vector-store.md)
- ADR: [`docs/adr/ADR-007-Chat-memory-strategy.md`](../../adr/ADR-007-Chat-memory-strategy.md)
