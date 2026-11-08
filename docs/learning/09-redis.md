# Redis

**Redis** (here, Redis Stack with the RediSearch/RedisJSON modules) is the platform's shared
infrastructure: vector search, conversation memory, and caching. This guide explains which Redis
abstractions the codebase uses and where each capability lives.

> Feature reference: [`docs/features/redis/README.md`](../features/redis/README.md)

## Concepts

- **Redis Stack** — Redis plus modules; RediSearch provides vector/similarity indexing.
- **Lettuce** — the reactive Redis client used by Spring Data Redis Reactive.
- **`ReactiveRedisTemplate`** — typed, reactive access to Redis values/lists; the platform configures
  one with string keys and JSON values.
- **Key prefixes + TTL** — namespacing and expiry are how the platform bounds memory growth.
- **Cache manager** — Spring Cache abstraction backed by Redis, configured declaratively.

## How it works in this codebase

The reactive template is defined in `config/RedisConfig`:

```java
RedisSerializationContext.<String, Object>newSerializationContext(valueSerializer)
    .key(keySerializer)          // StringRedisSerializer
    .value(valueSerializer)      // GenericJackson2JsonRedisSerializer
    ...
```

Redis is used in four places:

1. **Vector store** — `RedisSemanticSearchService` builds its own Jedis `RedisClient` and Spring AI
   `RedisVectorStore`, enabled by `vectorstore.redis.enabled=true`.
2. **Conversation memory** — `RedisConversationMemoryService`, enabled by `ai.memory.backend=redis`.
   Keys: `ai:memory:meta:<id>` and `ai:memory:messages:<id>`. Messages are pushed with `rightPush`,
   trimmed with `trim` to `maxMessages`, and both keys get a TTL on every write.
3. **Caching** — `config/RedisCacheConfig` defines a `RedisCacheConfiguration` (10-minute entry TTL,
   JSON values, nulls not cached) and a transaction-aware `RedisCacheManagerBuilderCustomizer`.
   No `@Cacheable` methods exist yet, so the manager is configured but unused.
4. **Rate limiting** — *not* Redis-backed: `RateLimitService` keeps an in-process sliding window in a
   `ConcurrentHashMap`.

```mermaid
flowchart LR
    MEM[RedisConversationMemoryService] --> RT[ReactiveRedisTemplate]
    CACHE[RedisCacheConfig] -. cache manager .-> RD
    VS[RedisSemanticSearchService] --> RV[Spring AI RedisVectorStore]
    RT --> RD[(Redis Stack)]
    RV --> RD
```

Connection settings live under `spring.data.redis.*` in `application.yml`, with a Lettuce pool and
explicit connect/command timeouts.

## Example

Run Redis Stack and observe memory keys:

```bash
docker compose up -d redis
AI_MEMORY_BACKEND=redis java -jar app.jar

redis-cli MODULE LIST                 # expect the 'search' module
redis-cli KEYS "ai:memory:*"
redis-cli TTL "ai:memory:meta:<conversationId>"
```

Configuration is environment-driven:

```yaml
spring:
  data:
    redis:
      host: ${REDIS_HOST:localhost}
      port: ${REDIS_PORT:6379}
      password: ${REDIS_PASSWORD:}
      connect-timeout: ${REDIS_CONNECT_TIMEOUT:3s}
      timeout: ${REDIS_TIMEOUT:2s}
```

## Common pitfalls

- **Wrong Redis flavour**: plain `redis:7` has no RediSearch; the vector store needs
  `redis/redis-stack-server` (the Compose file pins `7.4.0-v1`).
- **Never set `spring.data.redis.*` timeouts to unlimited** — the platform sets explicit connect and
  command timeouts to avoid thread pile-up when Redis degrades.
- **Memory backend is a toggle**: without `ai.memory.backend=redis`, the default
  `InMemoryConversationMemoryService` is active and nothing is persisted to Redis.
- **Cache is wired but idle**: configuring `RedisCacheConfig` alone does not cache anything; you must
  annotate methods with `@Cacheable` to use it.
- **Rate limiting is per-instance**: the in-memory `RateLimitService` window is not shared across app
  replicas, so it does not provide distributed throttling.

## Related

- Feature documentation: [`docs/features/redis/README.md`](../features/redis/README.md)
- Vector store learning: [`docs/learning/08-vector-store.md`](08-vector-store.md)
- Memory learning: [`docs/learning/03-memory.md`](03-memory.md)
