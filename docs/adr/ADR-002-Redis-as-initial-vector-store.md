# ADR-002 Redis as initial vector store

## Status

PROPOSED

## Context

The RAG module requires a vector store capable of similarity search, metadata filtering, index persistence, and horizontal scalability suitable for a production reference. The platform already uses Redis for chat memory, caching, and (optionally) distributed rate limiting, so introducing a second infrastructure component would add operational and Docker Compose complexity. Candidate vector stores each have different deployment footprints: PGVector needs a Postgres instance, Pinecone/Qdrant/Milvus/Weaviate are dedicated systems, and Elasticsearch/OpenSearch carry heavy JVM and indexing overhead. The reference platform needs a vector store that (a) runs in a single Docker container for local/dev, (b) integrates natively with Spring AI, and (c) supports the metadata filtering and similarity APIs that Phase 6/7 RAG requires.

## Decision

Use Redis with the Redis Stack (RediSearch + RedisJSON modules) as the exclusive vector store implementation for the initial delivery. Vector store access is mediated through a `VectorStore` port/abstraction owned by the application layer; business logic and RAG services depend only on that interface, never directly on `RedisVectorStore` APIs. Additional vector stores (PGVector, Qdrant, Pinecone, Milvus, OpenSearch, Elasticsearch) can be introduced later as pluggable implementations of the same port. Document ingestion, chunking, and embedding pipelines must not assume Redis-specific index or schema details.

## Alternatives

1. **PGVector** — run alongside (or reuse) a Postgres instance, storing embeddings in `vector` columns queried with L2/cosine operators via Spring AI's PgVectorStore.
2. **Qdrant** — dedicated open-source vector database with rich filtering and gRPC/REST APIs.
3. **Pinecone** — managed SaaS vector database; fully hosted with elastic scaling.
4. **Elasticsearch / OpenSearch** — dense vector support alongside full-text search for hybrid RAG.
5. **Milvus** — distributed, highly-scalable open-source vector database tuned for 1B+ vector workloads.

## Trade-offs

- **Redis vs. PGVector**: Redis Stack avoids provisioning a RDBMS and leverages the existing Redis footprint (memory, chat memory, rate limiting); PGVector benefits from transactional consistency with relational metadata and simpler joins to structured data, but requires a Postgres server or RDBMS skill set that the project does not yet depend on.
- **Redis vs. Qdrant / Milvus**: Qdrant and Milvus are purpose-built vector databases with richer quantisation, sharding, and performance curves at scale. Redis Stack's vector search is an add-on module, optimised for moderate dataset sizes and co-location with cache/memory workloads. For a reference/demo workload, Redis is strictly simpler to run.
- **Redis vs. Pinecone**: Pinecone removes operational burden entirely but is SaaS-only, requires API keys, cannot be run offline/air-gapped, and is unsuitable for local dev or Testcontainers. The reference platform must support a fully local Docker Compose stack.
- **Redis vs. Elasticsearch / OpenSearch**: Elasticsearch/OpenSearch excel at hybrid (keyword + dense vector) search and built-in ingest pipelines, but they are the most resource-heavy option in Docker, slower to start, and add a second JVM process on top of the Spring Boot app.

## Consequences

- **Positive**: Single Redis Stack container covers vector search, chat memory, and caching; Spring AI `RedisVectorStore` auto-configuration is available out of the box; excellent Testcontainers support via the Redis module (Redic Stack image); rich HNSW and FLAT index options with metadata filtering; zero new infrastructure skills required beyond Redis.
- **Negative**: Redis Stack licenses and module availability must be verified for target environments; vector index rebuild after large ingestion batches is not as mature as dedicated vector DBs; scaling Redis vectors beyond a single node requires clustering considerations that the initial implementation will not demonstrate; memory-based storage is costlier than disk-based alternatives for very large document corpora.
- **Mitigations**: Define a `VectorStore` port/interface with clear queries so RAG code never depends on `RedisVectorStore`; keep chunk metadata schema (documentId, fileName, contentType, source, pageNumber, category, tenantId, createdAt) provider-neutral; add a Spring profile + conditional bean that swaps in a second implementation once Phase 6 matures; benchmark ingestion and search throughput early so a scaling path to Qdrant/PGVector is documented before vector count grows.
