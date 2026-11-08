package com.nexusai.platform.vectorstore;

import reactor.core.publisher.Mono;

import java.util.List;

/**
 * Provider-neutral abstraction over vector storage and semantic search.
 *
 * <p>Business logic depends on this interface only. The default implementation is an in-memory
 * cosine-similarity store; activating the {@code vectorstore.redis.enabled} property swaps in a
 * Spring AI Redis (RediSearch) backed implementation. Neither Redis nor Spring AI types cross
 * this boundary.</p>
 */
public interface SemanticSearchService {

    /**
     * Embed and index the supplied documents, returning the number of vectors stored.
     */
    Mono<Integer> index(List<VectorDocument> documents);

    /**
     * Return the {@code topK} most semantically similar documents for the query.
     *
     * @param query    natural language query text
     * @param topK     maximum number of hits to return
     * @param tenantId optional tenant filter; ignored when blank
     */
    Mono<List<VectorSearchHit>> search(String query, int topK, String tenantId);

    /**
     * Remove the documents with the supplied identifiers.
     */
    Mono<Void> delete(List<String> ids);

    /**
     * Describe the active backend for diagnostics.
     */
    Mono<VectorStoreDescriptor> describe();
}
