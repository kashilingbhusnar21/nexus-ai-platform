# ADR-005 RAG architecture

## Status

PROPOSED

## Context

Retrieval-Augmented Generation is the platform's flagship capability and must be production-grade, extensible, and observable. The ingestion pipeline handles TXT/PDF/Markdown/HTML documents through readers, parsers, configurable chunking, metadata enrichment, embedding, and persistence into the vector store. The query pipeline must support question pre-processing, embedding, vector similarity search, metadata filtering, top-K selection, optional reranking / context compression / query rewriting / multi-query retrieval, context assembly, LLM answer generation, and citation return. A strong separation between pipeline stages is required so Phase 7 (Advanced RAG) can introduce new stages without rewriting the core. The pipeline must also honour multi-tenant readiness (tenantId on every document and retrieval filter) and prevent prompt injection / RAG poisoning by treating retrieved chunks as untrusted input.

## Decision

Implement RAG as a multi-stage pipeline with explicit typed interfaces for each stage: `DocumentReader`, `DocumentParser`, `TextSplitter`, `MetadataEnricher`, `EmbeddingEngine`, `VectorWriter`, `QueryPreprocessor`, `QueryRewriter`, `Retriever`, `MetadataFilter`, `Reranker`, `ContextCompressor`, `ContextAssembler`, `AnswerGenerator`, `CitationExtractor`. Concrete implementations live in `rag/` infrastructure sub-packages and are wired together by an `IngestionPipeline` and a `QueryPipeline` application service. The default pipeline implements a baseline chain (Document Reader → Parser → Splitter → Metadata Enricher → Embedding → Redis Vector Writer on ingest; Query Preprocessing → Embedding → Retriever → Metadata Filter → Context Assembler → LLM Answer Generator → Citation Extractor on query). Advanced RAG primitives (Query Rewriting, Multi-query Retrieval, Reranking, Context Compression, Conversational RAG) are introduced as optional, orderable pipeline stages that can be plugged into the query pipeline via configuration and Spring profile. Retrieved content is always marked untrusted before being inserted into the LLM prompt. Multi-tenant retrieval guarantees a non-optional `tenantId` filter in every vector search.

## Alternatives

1. **Monolithic `RagService` with private helper methods** — one class that calls Spring AI `VectorStore.similaritySearch()` and assembles the prompt inline.
2. **Use a higher-level orchestration library (LangChain4j, LlamaIndex for Java) for RAG primitives** — delegate chunking, retrieval, reranking, and agent loops to an external RAG framework.
3. **Hybrid (keyword + vector) search as the default** — require Elasticsearch/OpenSearch from day one and combine BM25 with dense vectors.
4. **Streaming ingestion/query only** — build everything around reactive/Flux pipelines and never block; make synchronous APIs a thin wrapper on streaming.

## Trade-offs

- **Explicit typed pipeline stages vs. monolithic service**: Typed stages add file count and interface ceremony, but make each stage independently unit-testable, swappable (e.g., plug a `SemanticSplitter` in for the default `TokenTextSplitter`), and observable (Micrometer timers per stage). A monolith is faster to write for the baseline but collapses under Phase 7 additions.
- **Self-built pipeline vs. LangChain4j/LlamaIndex**: Frameworks offer rich primitives out of the box, but add heavy dependencies, lock the platform into their abstractions alongside Spring AI's, and duplicate concepts (document, splitter, retriever) that Spring AI already defines. The platform's AI abstraction rule (Spring AI primary) favours composing Spring AI primitives with thin custom glue over a second framework.
- **Vector-only vs. hybrid search baseline**: Hybrid search produces better recall on structured documents and technical docs, but requires Elasticsearch/OpenSearch infrastructure and doubles the indexing path. The baseline ships vector-only on Redis; hybrid search is a documented Phase 7 extension via a swappable `Retriever` implementation.
- **Synchronous-first vs. streaming-first pipelines**: Streaming ingestion is essential for large PDF/docx files to avoid HTTP timeouts, but makes error aggregation and transactional semantics harder. The chosen approach uses sync APIs for small document uploads with an async batch ingestion endpoint for larger payloads; query streaming is always available via SSE.

## Consequences

- **Positive**: Each RAG stage is a single-responsibility component with clear tests; Phase 7 features drop in as additional pipeline stages without rewriting the baseline; per-stage Micrometer timers enable observability dashboards for RAG latency breakdown; tenant filtering is a mandatory decorator on `Retriever`, so leakage is architecturally prevented; retrieved-content untrusted marker makes prompt-injection mitigations auditable.
- **Negative**: More interfaces and wiring code than a one-line `similaritySearch()` call; incorrect ordering of pipeline stages can produce hard-to-debug quality regressions; advanced stage implementations (good reranker, robust query rewriter) require non-trivial prompt engineering or model calls of their own that add latency and cost.
- **Mitigations**: Provide sensible default stage ordering and an integration test that asserts the exact stage graph; record per-stage timing and chunk counts as structured log fields so quality/performance regressions are visible in CI; allow per-stage failures to be marked "degrade gracefully" vs. "fail fast" via configuration; add a RAG quality harness test suite using the sample documents so retrieval and answer quality are measured before and after any pipeline change.
