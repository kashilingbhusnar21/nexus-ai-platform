# RAG (Retrieval-Augmented Generation)

RAG grounds an LLM's answer in *your* documents. Instead of hoping the model memorized the answer,
you retrieve the most relevant passages at query time, put them in the prompt, and instruct the model
to answer only from that context.

## Concepts

- **Ingestion.** Documents are loaded, split into chunks (with overlap so ideas are not cut in half),
  and stored alongside metadata (source, category, tenant, file name…).
- **Retrieval.** At query time the question is matched against stored chunks; the best `topK` chunks
  become the context.
- **Grounded generation.** The system prompt tells the model to use only the provided context and to
  say so when the answer is absent — a guard against hallucination.
- **Citations.** Returning the retrieved sources lets users verify the answer.

## How it works in this codebase

`RagController` is mapped at `/api/v1/rag` (`src/main/java/com/nexusai/platform/controller/RagController.java`)
and delegates to `RagService` / `InMemoryRagService`
(`src/main/java/com/nexusai/platform/rag/InMemoryRagService.java`).

Ingestion (`ingestDocument`):

1. `validateContentType` accepts `text/plain`, `text/markdown`, `text/html`, `application/json`,
   `application/x-ndjson`.
2. `splitIntoChunks` produces overlapping windows sized by `rag.chunking.chunk-size` /
   `rag.chunking.overlap`, with ids like `{documentId}-chunk-1`.
3. A `StoredDocument` (content, chunks, sha-256 checksum, metadata, `INGESTED` status) is put in a
   `ConcurrentHashMap`.

Query (`query`):

1. Candidate chunks are filtered by `tenantId` and `category` (metadata filtering).
2. `scoreChunk` scores each chunk by token overlap plus density/title boosts; only chunks with
   `score > 0` survive, sorted descending and limited to `topK`.
3. `buildContext` writes a header per chunk (`documentId`, `fileName`, `chunkId`, `score`) followed
   by the text.
4. `generateAnswer` resolves `rag-system` and calls the model.

The grounding prompt (`src/main/resources/prompts/rag-system.st`):

```text
You are an AI assistant that answers questions only using the provided context.
If the answer is not contained in the context, respond with "{noDataPhrase}".
```

When nothing matches, the service returns the fixed phrase
`Sufficient information was not found in the retrieved documents.` with empty sources and **without
calling the LLM** — a cheap and safe fallback.

## Advanced RAG

`AdvancedRagService` (`src/main/java/com/nexusai/platform/rag/advanced/AdvancedRagService.java`) layers
optional stages before generation, each driven by a `rag.advanced.*` flag:

- **Query rewriting** — `QueryRewriter.rewrite` asks the LLM for a cleaner search query (falls back
  to the original on failure).
- **Multi-query** — `QueryRewriter.multiQuery` generates several queries, each retrieved and merged.
- **Reranking** — `Reranker` dedupes by `documentId|chunkId` and boosts term/file-name overlap.
- **Context compression** — `ContextCompressor` trims the assembled context to a character budget,
  cutting at sentence boundaries.
- **Conversational RAG** — recent history from `ConversationMemoryService` is summarized and passed
  into the rewriter so follow-up questions resolve correctly.

> The `rag.advanced.*` properties are not set in any profile, so these stages default to *disabled*.
> Configure them to activate the advanced pipeline.

## Example

```bash
# 1. Ingest
curl -s -X POST http://localhost:8080/api/v1/rag/documents \
  -H "Content-Type: application/json" \
  -d '{"content":"Employees receive 20 paid vacation days per year.","fileName":"employee-handbook.md","contentType":"text/markdown","category":"HR","tenantId":"tenant-a"}'

# 2. Query
curl -s -X POST http://localhost:8080/api/v1/rag/query \
  -H "Content-Type: application/json" \
  -d '{"question":"What is the leave policy?","topK":5,"category":"HR","tenantId":"tenant-a"}'
```

```json
{
  "answer": "Employees receive 20 paid vacation days per year.",
  "sources": [
    {
      "documentId": "…",
      "fileName": "employee-handbook.md",
      "chunkId": "…-chunk-1",
      "score": 2.0,
      "snippet": "Employees receive 20 paid vacation days per year.",
      "category": "HR",
      "tenantId": "tenant-a"
    }
  ]
}
```

## Common pitfalls

- **Chunk too large or too small.** Long chunks dilute relevance; tiny chunks lose context. Tune
  `chunk-size` / `overlap` to your documents and verify with real queries.
- **No no-data path.** A RAG system that always answers will hallucinate. Keep the explicit
  "not found" response and instruct the model to use it.
- **Skipping metadata filters.** Always filter by `tenantId` in multi-tenant systems, otherwise one
  tenant's documents can leak into another tenant's results.
- **Exposing retrieval internals.** Return user-facing citation fields (file, page, score, snippet),
  not raw vector-store ids or distances.
- **Assuming vector search when it is lexical.** This implementation scores by token overlap; it will
  miss synonyms and paraphrases that an embedding-based store would catch.

See the full feature documentation: `[docs/features/rag/README.md](../../features/rag/README.md)`.
