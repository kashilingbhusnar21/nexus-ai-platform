# Vector Store

A **vector store** indexes embedding vectors and answers *semantic* queries — "find the documents most
similar in meaning to this text" — rather than keyword matches. This guide explains how the Spring AI
Reference Platform implements semantic search behind a provider-neutral port.

> Feature reference: [`docs/features/vectorstore/README.md`](../features/vectorstore/README.md)

## Concepts

- **Embedding** — a `float[]` produced by an `EmbeddingModel` that captures the meaning of a text.
- **Vector store** — a store that persists embeddings and performs similarity search (cosine/L2/dot).
- **Similarity score** — a numeric closeness; higher means more similar for cosine.
- **Metadata filter** — a pre-filter on document attributes (e.g. `tenantId`) applied during search.
- **Ports and adapters** — application code depends on an interface (`SemanticSearchService`); the
  concrete store (in-memory or Redis) is an implementation detail.

## How it works in this codebase

The port is `SemanticSearchService`
(`src/main/java/com/nexusai/platform/vectorstore/SemanticSearchService.java`) with four operations:
`index`, `search`, `delete`, `describe`. No Redis or Spring AI type appears in its signature.

Two adapters are selected by configuration:

- `InMemorySemanticSearchService` — default. Stores `IndexedVector` records in a `ConcurrentHashMap`
  and ranks with cosine similarity; active when `vectorstore.redis.enabled=false` (the
  `matchIfMissing` default).
- `RedisSemanticSearchService` — Spring AI `RedisVectorStore` (RediSearch); active when
  `vectorstore.redis.enabled=true`.

Both delegate to the platform `EmbeddingService`. The Redis adapter bridges the two worlds with
`EmbeddingServiceEmbeddingModel`, a Spring AI `EmbeddingModel` implementation that calls
`embeddingService.embed(text).block()` — so the vector store computes vectors through the same pipeline
(including the deterministic fallback) as the rest of the platform.

Data records:

- `VectorDocument(String id, String content, Map<String,Object> metadata)`
- `VectorSearchHit(String id, String content, Double score, Map<String,Object> metadata)`
- `VectorStoreDescriptor(String backend, String indexName, Integer dimensions, Long documentCount, boolean schemaInitialized)`

```mermaid
flowchart LR
    Q[Query text] --> E[EmbeddingService.embed]
    E --> S[SemanticSearchService.search]
    S --> R{backend}
    R -->|in-memory| C[cosine similarity + sort]
    R -->|redis| F[RediSearch + tenant filter]
    C --> H[VectorSearchHit list]
    F --> H
```

## Example

Index two documents and search (in-memory backend):

```bash
curl -s -X POST http://localhost:8080/api/v1/embeddings/vector-store/documents \
  -H "Content-Type: application/json" \
  -d '{"documents":[
        {"id":"java","content":"Java concurrency primitives","metadata":{"tenantId":"acme"}},
        {"id":"python","content":"Python asyncio","metadata":{"tenantId":"acme"}}]}'

curl -s -X POST http://localhost:8080/api/v1/embeddings/vector-store/search \
  -H "Content-Type: application/json" \
  -d '{"query":"java","topK":5,"tenantId":"acme"}'
```

The Java-document hit is returned first because its query embedding is closest.

## Common pitfalls

- **`topK` is clamped**: the implementations cap at `MAX_TOP_K = 50` and default to `DEFAULT_TOP_K = 5`
  when `topK <= 0`. `vectorstore.redis.top-k-default` is bound but not read by the services.
- **Tenant filter is opt-in**: passing a blank `tenantId` returns results from every tenant. Enforce a
  tenant value at the API boundary for multi-tenant deployments.
- **Schema creation timing**: the Redis index is created lazily on first use, so a Redis outage at
  start-up does not fail boot — but the first query after Redis returns will pay the creation cost.
- **Embedding dimension drift**: mixing embeddings from different models corrupts similarity; the
  Redis adapter deliberately reuses the single `EmbeddingService`.
- **Empty inputs are rejected**: indexing an empty list or searching with a blank query raises a
  validation error.

## Related

- Feature documentation: [`docs/features/vectorstore/README.md`](../features/vectorstore/README.md)
- Redis usage: [`docs/features/redis/README.md`](../features/redis/README.md)
- RAG learning: [`docs/learning/07-rag.md`](07-rag.md)
