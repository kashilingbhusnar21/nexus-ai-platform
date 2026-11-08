# RAG — Feature Documentation

## Overview & Requirements

Retrieval-Augmented Generation (RAG) lets the application answer questions using ingested
documents rather than the model's parametric memory alone. Documents are ingested, split into
overlapping chunks, scored against the question, filtered by metadata, assembled into a bounded
context, and finally handed to the LLM which is instructed to answer only from that context and to
refuse otherwise.

Requirements satisfied (project specification):

- §18 RAG Architecture — ingestion → chunking → metadata → retrieval → context → prompt → LLM → answer + sources.
- §19 Document Ingestion — `POST /api/v1/rag/documents`, `POST /api/v1/rag/documents/upload`, `GET /api/v1/rag/documents`, `DELETE /api/v1/rag/documents/{documentId}`.
- §20 Document Chunking — configurable `chunk-size` / `overlap`; metadata (documentId, fileName, contentType, source, page, category, tenantId, createdAt).
- §21 RAG Query — `POST /api/v1/rag/query` with a "no sufficient information" fallback to discourage hallucination.
- §22 Advanced RAG — query rewriting, multi-query retrieval, metadata filtering, reranking abstraction, context compression, conversational RAG.
- §23 RAG Citations — source metadata exposed on every response without leaking vector-store internals.

> The current implementation is an **in-memory** RAG slice (`InMemoryRagService`). The Redis vector
> store starter is wired in the build but the RAG retrieval path does not use embeddings/Redis yet;
> see [Known deviations](#known-deviations-from-the-spec).

## Implementation Details

| Class | Responsibility |
|-------|----------------|
| `src/main/java/com/nexusai/platform/controller/RagController.java` | REST surface for ingest/list/delete/query/advanced-query/explain. |
| `src/main/java/com/nexusai/platform/rag/RagService.java` | Service interface. |
| `src/main/java/com/nexusai/platform/rag/InMemoryRagService.java` | In-memory store (`ConcurrentHashMap`), chunking, lexical scoring, metadata filtering, context construction, LLM answer generation. |
| `src/main/java/com/nexusai/platform/rag/advanced/AdvancedRagService.java` | Orchestrates rewrite → multi-query → retrieve → rerank → compress → conversational answer. |
| `src/main/java/com/nexusai/platform/rag/advanced/AdvancedRagOrchestrator.java` / `DefaultAdvancedRagOrchestrator.java` | Interface + delegating implementation exposed to the controller. |
| `src/main/java/com/nexusai/platform/rag/advanced/QueryRewriter.java` | LLM-based query rewrite and multi-query generation. |
| `src/main/java/com/nexusai/platform/rag/advanced/Reranker.java` | Heuristic reranker: dedupes by `documentId|chunkId`, boosts term/file-name overlap, keeps top-N. |
| `src/main/java/com/nexusai/platform/rag/advanced/ContextCompressor.java` | Character-budget context compression with sentence-boundary truncation. |
| `src/main/java/com/nexusai/platform/config/RagProperties.java` | Typed configuration (`rag.*`). |
| `src/main/resources/prompts/rag-system.st` | Grounded-answer system prompt with the no-data phrase. |

### Ingestion & retrieval pipeline

```mermaid
flowchart LR
    D[Document TEXT / MD / HTML / JSON] --> V{validateContentType}
    V --> CH[splitIntoChunks chunk-size/overlap]
    CH --> DOC[StoredDocument + metadata + sha256]
    DOC --> STORE[(in-memory map)]
    Q[Question] --> F[filters tenantId / category]
    STORE --> F
    F --> SC[token-overlap scoring topK]
    SC --> CTX[buildContext with source headers]
    CTX --> LLM[ChatClient + rag-system.st]
    LLM --> ANS[answer + citations]
```

- **Chunking** (`splitIntoChunks`): fixed-size windows of `rag.chunking.chunk-size`, overlap of
  `rag.chunking.overlap`; each chunk id is `{documentId}-chunk-{n}`, with start/end offsets.
- **Scoring** (`scoreChunk`): count of shared tokens (>=2 chars) + a density boost when the chunk
  contains the raw question + a title boost when query terms appear in the file name. Only chunks
  with `score > 0` are kept.
- **Filtering**: `filterByTenant` and `filterByCategory` (case-insensitive equality) prevent
  cross-tenant/cross-category leakage; both are no-ops when the request omits the field.
- **Citations** (`buildSource`): `documentId`, `fileName`, `page`, `chunkId`, `score`, a 240-char
  `snippet`, `sourceUri`, `category`, `tenantId`, `contentType`. No vector-store internals leak.
- **No-data behavior**: when no chunk scores above zero, the fixed phrase
  `Sufficient information was not found in the retrieved documents.` is returned with empty sources
  and zero generation latency, without calling the LLM.

### Advanced RAG

`AdvancedRagService.advancedQuery` applies, in order, the flags from `rag.advanced`:

1. **Conversational** — when enabled and a `conversationId` is supplied, the last ≥6 messages are
   summarized (`ConversationMemoryService`) and fed into the rewriter.
2. **Query rewriting** — `QueryRewriter.rewrite(question, history)` (LLM); on any failure it falls
   back to the original question.
3. **Multi-query** — `QueryRewriter.multiQuery(question, n)` generates 2–8 queries; each is
   retrieved and the results combined. Falls back to derived variants on failure.
4. **Retrieval** — delegates to `RagService.query` (retrieval only), tolerating per-query errors.
5. **Reranking** — `Reranker.rerank` dedupes and re-scores, keeping `rerankTopN`.
6. **Context compression** — `ContextCompressor.compress` trims to `contextCompressionTargetChars`.

The response `metadata` records `candidateChunksScanned`, `topK`, `queryRewrite`, `conversational`
and `reranker` so callers can see which stages ran.

## API Specification

`RagController` is mapped at `/api/v1/rag`; all routes are under `/api/v1/**` and therefore require
authentication per `src/main/java/com/nexusai/platform/security/SecurityConfig.java`.

| Method | Path | Auth | Description |
|--------|------|------|-------------|
| POST | `/api/v1/rag/documents` | Authenticated (JWT) | Ingest a document from JSON (inline `content`). |
| POST | `/api/v1/rag/documents/upload` | Authenticated (JWT) | Ingest an uploaded file (`multipart/form-data`, part `file`). |
| GET | `/api/v1/rag/documents` | Authenticated (JWT) | List ingested documents (newest first). |
| DELETE | `/api/v1/rag/documents/{documentId}` | Authenticated (JWT) | Delete a document (204; 404 if unknown). |
| POST | `/api/v1/rag/query` | Authenticated (JWT) | Grounded question answering with citations. |
| POST | `/api/v1/rag/query/advanced` | Authenticated (JWT) | RAG with rewrite/multi-query/rerank/compression/conversational stages. |
| GET | `/api/v1/rag/query/explain` | Authenticated (JWT) | Return only the ranked sources for a question (query params bind to `RagQueryRequest`). |

### Ingest (JSON)

Request (`RagDocumentIngestRequest`):

```json
{
  "content": "Employees receive 20 vacation days.",
  "fileName": "employee-handbook.md",
  "contentType": "text/markdown",
  "source": "upload",
  "category": "HR",
  "tenantId": "tenant-a"
}
```

`content` (max 200,000), `fileName` (max 255) and `contentType` (max 100) are required; `source`,
`category`, `tenantId` are optional metadata. Accepted `contentType` values:
`text/plain`, `text/markdown`, `text/html`, `application/json`, `application/x-ndjson`
(plus any extras in `rag.ingest.allowed-content-types`).

Response (`RagDocumentResponse`):

```json
{
  "documentId": "doc-1",
  "fileName": "employee-handbook.md",
  "contentType": "text/markdown",
  "source": "upload",
  "category": "HR",
  "tenantId": "tenant-a",
  "chunkCount": 3,
  "sizeBytes": 40,
  "pageCount": 1,
  "checksum": "…sha-256 hex…",
  "status": "INGESTED",
  "createdAt": "2026-09-14T10:00:00Z"
}
```

### Upload (multipart)

| Part / param | Required | Notes |
|--------------|----------|-------|
| `file` (part) | yes | Content type guessed from extension when absent; size limited by `rag.ingest.max-file-size-bytes` (default 10 MB). |
| `source` (query) | no | Metadata. |
| `category` (query) | no | Metadata / retrieval filter. |
| `tenantId` (query) | no | Metadata / retrieval filter. |

Response (`RagUploadResponse`): `documentId`, `fileName`, `contentType`, `sizeBytes`, `chunkCount`,
`status`, `message`, `createdAt`.

### Query

Request (`RagQueryRequest`):

```json
{
  "question": "What is the leave policy?",
  "topK": 5,
  "conversationId": "abc-123",
  "category": "HR",
  "tenantId": "tenant-a"
}
```

`question` required (max 10,000); `topK` 1–20 (default from `rag.top-k-default`); `category` and
`tenantId` act as retrieval metadata filters; `conversationId` is used only by the advanced flow.

Response (`RagQueryResponse`):

```json
{
  "answer": "Employees receive 20 paid vacation days.",
  "sources": [
    {
      "documentId": "doc-1",
      "fileName": "employee-handbook.md",
      "page": null,
      "chunkId": "doc-1-chunk-1",
      "score": 2.0,
      "snippet": "Company leave policy: Employees receive 20 paid vacation days…",
      "sourceUri": "upload",
      "category": "HR",
      "tenantId": "tenant-a",
      "contentType": "text/markdown"
    }
  ],
  "retrievalLatencyMs": 15,
  "generationLatencyMs": 120,
  "metadata": {
    "candidateChunksScanned": 1,
    "topK": 3
  }
}
```

## Configuration

Bound via `src/main/java/com/nexusai/platform/config/RagProperties.java` (`@ConfigurationProperties(prefix = "rag")`).

| Property | Env var | Default | Description |
|----------|---------|---------|-------------|
| `rag.chunking.chunk-size` | `RAG_CHUNK_SIZE` | `1000` | Target chunk size in characters. |
| `rag.chunking.overlap` | `RAG_CHUNK_OVERLAP` | `200` | Overlap between consecutive chunks. |
| `rag.chunking.splitter` | — | `null` | Splitter strategy key (reserved; not currently consumed by `InMemoryRagService`). |
| `rag.top-k-default` | `RAG_TOP_K_DEFAULT` | `5` | Default `topK` when the request omits it. |
| `rag.ingest.max-file-size-bytes` | — | `10485760` (10 MB, in code) | Max upload size; not present in `application.yml`, so the code default applies. |
| `rag.ingest.allowed-content-types` | — | base set in code | Extra content types merged with the built-in set. |
| `rag.advanced.query-rewrite-enabled` | — | `false` | Enable LLM query rewriting. |
| `rag.advanced.multi-query-enabled` | — | `false` | Enable multi-query retrieval. |
| `rag.advanced.multi-query-count` | — | `3` | Number of generated queries (clamped 2–8). |
| `rag.advanced.rerank-enabled` | — | `false` | Enable reranking. |
| `rag.advanced.reranker` | — | `null` | Reranker name reported in `metadata.reranker`. |
| `rag.advanced.rerank-top-n` | — | `10` | Sources kept after reranking. |
| `rag.advanced.context-compression-enabled` | — | `false` | Enable context compression. |
| `rag.advanced.context-compression-target-chars` | — | `4000` | Compression budget in characters. |
| `rag.advanced.conversational-enabled` | — | `false` | Enable conversational RAG (requires `conversationId`). |

> `application.yml` only configures `rag.chunking.*` and `rag.top-k-default`. Because `rag.advanced`
> is not present in any profile, `AdvancedRagService.isAdv()` falls back to an all-disabled default
> (`new RagProperties.Advanced(false,false,3,false,null,10,false,4000,false)`), so
> `/api/v1/rag/query/advanced` currently behaves like a plain retrieval unless you configure
> `rag.advanced.*`.

## Dependencies

| Dependency | Why |
|------------|-----|
| `org.springframework.ai:spring-ai-starter-model-google-genai` | `ChatClient` for grounded answer generation and query rewriting. |
| `org.springframework.ai:spring-ai-starter-vector-store-redis` | Wired for the planned Redis-backed vector store; not exercised by the in-memory RAG path. |
| `org.springframework.boot:spring-boot-starter-webflux` | Reactive controllers and `Flux` streaming of document lists. |
| `org.springframework.boot:spring-boot-starter-validation` | Request DTO validation. |
| `org.springframework.boot:spring-boot-starter-json` | Jackson for JSON responses. |

## Usage

```bash
# Ingest inline content
curl -s -X POST http://localhost:8080/api/v1/rag/documents \
  -H "Content-Type: application/json" \
  -H "Authorization: Bearer $TOKEN" \
  -d '{"content":"Employees receive 20 vacation days.","fileName":"employee-handbook.md","contentType":"text/markdown","category":"HR","tenantId":"tenant-a"}'

# Upload a file from src/main/resources/sample-documents
curl -s -X POST "http://localhost:8080/api/v1/rag/documents/upload?category=HR&tenantId=tenant-a" \
  -H "Authorization: Bearer $TOKEN" \
  -F "file=@sample-documents/employee-handbook.md;type=text/markdown"

# List / delete
curl -s http://localhost:8080/api/v1/rag/documents -H "Authorization: Bearer $TOKEN"
curl -s -X DELETE http://localhost:8080/api/v1/rag/documents/doc-1 -H "Authorization: Bearer $TOKEN"

# Query with citations
curl -s -X POST http://localhost:8080/api/v1/rag/query \
  -H "Content-Type: application/json" \
  -H "Authorization: Bearer $TOKEN" \
  -d '{"question":"What is the leave policy?","topK":5,"category":"HR","tenantId":"tenant-a"}'

# Advanced query and source-explanation
curl -s -X POST http://localhost:8080/api/v1/rag/query/advanced \
  -H "Content-Type: application/json" -H "Authorization: Bearer $TOKEN" \
  -d '{"question":"What is the leave policy?","topK":5,"conversationId":"abc-123"}'
curl -s "http://localhost:8080/api/v1/rag/query/explain?question=leave%20policy&topK=5" \
  -H "Authorization: Bearer $TOKEN"
```

## Testing

| Test class | Coverage |
|------------|----------|
| `src/test/java/com/nexusai/platform/controller/RagControllerTest.java` | `WebTestClient`: ingest returns metadata, blank content → 400, list documents, query returns answer + sources, delete returns 204. |
| `src/test/java/com/nexusai/platform/rag/InMemoryRagServiceTest.java` | Chunk splitting at configured size, delete of unknown id → `SwResourceNotFoundException`, no-match returns the no-data phrase, matching returns a cited answer, listing is newest-first. |
| `src/test/java/com/nexusai/platform/dto/RagDtoValidationTest.java` | Bean Validation boundaries on `RagDocumentIngestRequest` and `RagQueryRequest` (`NotBlank`, `Min`/`Max` on `topK`). |

## Known deviations from the spec

- **No vector store / embeddings in the RAG path.** §18/§19 of the spec describe a Redis vector
  store with embedding-based retrieval and PDF/Markdown/HTML/TXT loaders. This implementation keeps
  documents in an in-memory map and scores with lexical token overlap
  (`InMemoryRagService.scoreChunk`). PDF is explicitly rejected during decode
  ("PDF extraction not available in in-memory RAG slice").
- **Advanced stages default off.** The `rag.advanced.*` properties are not set in any profile, so
  rewrite/multi-query/rerank/compression/conversational are disabled unless configured.
- **`page` may be derived, not parsed.** Page numbers are estimated from character offsets
  (`derivePageForChunk`, ~3000 chars/page) rather than read from real document pagination.

## Related

- Learning doc: `[docs/learning/07-rag.md](../../learning/07-rag.md)`
