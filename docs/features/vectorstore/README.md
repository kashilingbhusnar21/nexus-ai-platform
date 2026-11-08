# Vector Store — Feature Documentation

## Overview & Requirements

The vector store feature provides a **provider-neutral semantic search abstraction**: application code
depends only on the `SemanticSearchService` port, never on a concrete vector database. Two
implementations are shipped:

- **`InMemorySemanticSearchService`** — the default. Stores vectors in a `ConcurrentHashMap` and ranks
  them with cosine similarity. Active unless `vectorstore.redis.enabled=true`.
- **`RedisSemanticSearchService`** — a Spring AI `RedisVectorStore` (RediSearch) backed implementation.
  Active when `vectorstore.redis.enabled=true`.

Both implementations delegate embedding to the single, platform-wide `EmbeddingService`
(`src/main/java/com/nexusai/platform/embedding/EmbeddingService.java`), so vector dimensions and the
deterministic fallback stay consistent across the platform.

This feature satisfies the PROJECT_SPEC §16 "Vector Store" requirement (a `vectorstore/` module with a
Redis initial implementation and no business-logic coupling to Redis APIs) and the metadata-filtering /
semantic-search portion of §17–§21.

## Implementation Details

| Class | Responsibility |
|-------|----------------|
| `SemanticSearchService` | Port: `index`, `search`, `delete`, `describe`. No Redis / Spring AI types cross this boundary. |
| `InMemorySemanticSearchService` | Default adapter; cosine similarity over `EmbeddingService` vectors. |
| `RedisSemanticSearchService` | `RedisVectorStore` (RediSearch) adapter; builds its own `RedisClient` and `RedisVectorStore`. |
| `EmbeddingServiceEmbeddingModel` | Adapts the platform `EmbeddingService` to Spring AI's `EmbeddingModel` so the Redis vector store "sees" the platform embedding pipeline. |
| `VectorDocument` | Record: `id`, `content`, `metadata` (used for filtering, e.g. `tenantId`). |
| `VectorSearchHit` | Record: `id`, `content`, `score`, `metadata`. |
| `VectorStoreDescriptor` | Record: `backend`, `indexName`, `dimensions`, `documentCount`, `schemaInitialized`. |
| `VectorStoreController` | REST surface under `/api/v1/embeddings/vector-store`. |

Key behavior:

- **Backend selection** is done with `@ConditionalOnProperty`:
  `InMemorySemanticSearchService` is `matchIfMissing = true` (`vectorstore.redis.enabled=false`),
  `RedisSemanticSearchService` requires `vectorstore.redis.enabled=true`.
- **Bounded top-K** — both services clamp `topK` with internal constants `DEFAULT_TOP_K = 5` and
  `MAX_TOP_K = 50` (`src/main/java/com/nexusai/platform/vectorstore/InMemorySemanticSearchService.java:31`,
  `.../RedisSemanticSearchService.java:38`).
- **Tenant filtering** — both services accept an optional `tenantId`. The in-memory service compares
  the `tenantId` metadata value; the Redis service emits a Spring AI `Filter.Expression` (`EQ` on the
  `tenantId` TAG field).
- **Redis schema initialization is deferred** (`ensureSchemaInitialized()`) so a Redis outage during
  start-up does not prevent the application from booting; it is retried on the next call once Redis is
  reachable.
- **Metadata is stringified before storage** in the Redis path so declared TAG fields index
  consistently.

Flow:

```mermaid
flowchart LR
    C[VectorStoreController] --> S[SemanticSearchService]
    S --> I[InMemorySemanticSearchService]
    S --> R[RedisSemanticSearchService]
    I --> E[EmbeddingService]
    R --> E
    R --> RV[Spring AI RedisVectorStore]
    RV --> RD[(Redis Stack / RediSearch)]
    E --> M[Spring AI EmbeddingModel]
```

## API Specification

Base path: `/api/v1/embeddings/vector-store` (`VectorStoreController`). All routes fall under
`/api/v1/**` and therefore require an **authenticated** caller per `SecurityConfig`
(`src/main/java/com/nexusai/platform/security/SecurityConfig.java:50`).

| Method | Path | Auth | Description |
|--------|------|------|-------------|
| POST | `/api/v1/embeddings/vector-store/documents` | authenticated | Embed and index one or more documents; returns the indexed count. |
| POST | `/api/v1/embeddings/vector-store/search` | authenticated | Semantic search; returns ranked `VectorSearchHit` list. |
| GET | `/api/v1/embeddings/vector-store` | authenticated | Describe the active backend (`VectorStoreDescriptor`). |
| DELETE | `/api/v1/embeddings/vector-store/documents?ids=...` | authenticated | Delete documents by id; omitting `ids` clears the store. Returns `204 No Content`. |

Request DTOs are the nested records `DocumentInput`, `IndexRequest`, `SearchRequest` in
`VectorStoreController`.

Index request:

```json
{
  "documents": [
    {
      "id": "doc-1",
      "content": "Spring Boot is a Java framework.",
      "metadata": { "tenantId": "acme", "category": "GUIDE" }
    }
  ]
}
```

Index response (`IndexResponse`):

```json
{ "indexed": 1 }
```

Search request (`SearchRequest`) — `topK` defaults to 0 (service applies 5) and `tenantId` is optional:

```json
{
  "query": "Java framework",
  "topK": 5,
  "tenantId": "acme"
}
```

Search response (`List<VectorSearchHit>`):

```json
[
  {
    "id": "doc-1",
    "content": "Spring Boot is a Java framework.",
    "score": 0.87,
    "metadata": { "tenantId": "acme", "category": "GUIDE" }
  }
]
```

Describe response (`VectorStoreDescriptor`):

```json
{
  "backend": "in-memory-cosine",
  "indexName": "n/a",
  "dimensions": 64,
  "documentCount": 1,
  "schemaInitialized": true
}
```

Validation (Jakarta Bean Validation on the nested records):

- `documents` must not be empty; each `content` is `@NotBlank` and `@Size(max = 80_000)`.
- `query` is `@NotBlank` and `@Size(max = 80_000)`.

See also the embedding REST surface at `/api/v1/embeddings` (`EmbeddingController`), documented in
`src/main/java/com/nexusai/platform/controller/EmbeddingController.java`.

## Configuration

Bound by `VectorStoreProperties` (`src/main/java/com/nexusai/platform/config/VectorStoreProperties.java`,
prefix `vectorstore.redis`) and resolved in `application.yml`.

| Property | Env var | Default | Description |
|----------|---------|---------|-------------|
| `vectorstore.redis.enabled` | `VECTORSTORE_REDIS_ENABLED` | `false` | Selects `RedisSemanticSearchService` (true) vs `InMemorySemanticSearchService` (false). |
| `vectorstore.redis.index-name` | `VECTORSTORE_REDIS_INDEX` | `spring-ai-index` | RediSearch index name. |
| `vectorstore.redis.prefix` | `VECTORSTORE_REDIS_PREFIX` | `spring-ai-doc:` | Redis key prefix for documents. |
| `vectorstore.redis.initialize-schema` | `VECTORSTORE_REDIS_INIT_SCHEMA` | `true` | Create the RediSearch index on first use. |
| `vectorstore.redis.host` | `REDIS_HOST` | `localhost` | Redis host for the dedicated vector client. |
| `vectorstore.redis.port` | `REDIS_PORT` | `6379` | Redis port. |
| `vectorstore.redis.password` | `REDIS_PASSWORD` | (empty) | Redis password, if any. |
| `vectorstore.redis.database` | `VECTORSTORE_REDIS_DATABASE` | `0` | Redis logical database. |
| `vectorstore.redis.top-k-default` | `VECTORSTORE_REDIS_TOP_K` | `5` | Bound property (see note). |
| `vectorstore.redis.metadata-fields` | — | `tenantId, category, source, documentId, fileName` | Metadata fields declared as RediSearch TAG fields. |

Note: `topKDefault` is bound from configuration but is **not read** by the search implementations,
which use the internal `DEFAULT_TOP_K = 5` / `MAX_TOP_K = 50` constants; the effective `topK` comes
from the request body.

Profile notes: `application-local.yml`, `application-docker.yml` and `application-test.yml` all
exclude `RedisVectorStoreAutoConfiguration`; the Redis implementation builds its own client/store and
does not rely on that auto-configuration.

## Dependencies

From `build.gradle`:

- `org.springframework.ai:spring-ai-starter-vector-store-redis` — brings Spring AI `RedisVectorStore`
  and RediSearch integration.
- `org.springframework.boot:spring-boot-starter-data-redis-reactive` — reactive Redis client used for
  memory/cache; the vector client additionally uses Jedis (`redis.clients.jedis`, transitive).
- `spring-ai-starter-model-google-genai` — provides the `EmbeddingModel` bean consumed by
  `EmbeddingService` when present.

## Usage

Start with the in-memory backend (default). Index and search:

```bash
# Index a document
curl -s -X POST http://localhost:8080/api/v1/embeddings/vector-store/documents \
  -H "Content-Type: application/json" \
  -d '{"documents":[{"id":"doc-1","content":"Spring Boot is a Java framework.","metadata":{"tenantId":"acme"}}]}'

# Semantic search (scoped to a tenant)
curl -s -X POST http://localhost:8080/api/v1/embeddings/vector-store/search \
  -H "Content-Type: application/json" \
  -d '{"query":"Java framework","topK":5,"tenantId":"acme"}'

# Inspect the active backend
curl -s http://localhost:8080/api/v1/embeddings/vector-store

# Delete specific ids (or clear all by omitting ids)
curl -s -X DELETE "http://localhost:8080/api/v1/embeddings/vector-store/documents?ids=doc-1"
```

Switch to the Redis backend:

```bash
VECTORSTORE_REDIS_ENABLED=true docker compose up -d   # Redis Stack image redis/redis-stack-server:7.4.0-v1
```

## Testing

| Test class | Coverage |
|------------|----------|
| `src/test/java/com/nexusai/platform/vectorstore/InMemorySemanticSearchServiceTest.java` | Index/describe, ranking, tenant filter, empty-list and blank-query rejection, delete-by-id. |
| `src/test/java/com/nexusai/platform/vectorstore/RedisSemanticSearchServiceTest.java` | Testcontainers (`redis/redis-stack-server:7.4.0-v1`) integration: index/describe, closest-document ranking, tenant filter. Auto-skipped without Docker. |
| `src/test/java/com/nexusai/platform/config/ConfigurationPropertiesBindingTest.java` | Verifies property classes (incl. `AiProperties`, `RagProperties`) bind under the `test` profile. |

## Related

- Learning doc: [`docs/learning/08-vector-store.md`](../../learning/08-vector-store.md)
- Redis feature: [`docs/features/redis/README.md`](../redis/README.md)
- Embedding service: `src/main/java/com/nexusai/platform/embedding/EmbeddingService.java`
- ADR: [`docs/adr/ADR-002-Redis-as-initial-vector-store.md`](../../adr/ADR-002-Redis-as-initial-vector-store.md)
