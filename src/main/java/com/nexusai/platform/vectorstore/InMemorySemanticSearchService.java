package com.nexusai.platform.vectorstore;

import com.nexusai.platform.config.VectorStoreProperties;
import com.nexusai.platform.embedding.EmbeddingService;
import com.nexusai.platform.exception.SwValidationException;
import lombok.extern.slf4j.Slf4j;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Service;
import org.springframework.util.StringUtils;
import reactor.core.publisher.Flux;
import reactor.core.publisher.Mono;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ConcurrentMap;

/**
 * Default {@link SemanticSearchService} backed by an in-memory map and cosine similarity over
 * embeddings produced by {@link EmbeddingService}. Active unless {@code vectorstore.redis.enabled}
 * is set to {@code true}.
 */
@Slf4j
@Service
@ConditionalOnProperty(prefix = "vectorstore.redis", name = "enabled", havingValue = "false", matchIfMissing = true)
public class InMemorySemanticSearchService implements SemanticSearchService {

    private static final int DEFAULT_TOP_K = 5;
    private static final int MAX_TOP_K = 50;

    private final EmbeddingService embeddingService;
    private final int defaultTopK;
    private final ConcurrentMap<String, IndexedVector> store = new ConcurrentHashMap<>();

    public InMemorySemanticSearchService(EmbeddingService embeddingService, VectorStoreProperties properties) {
        this.embeddingService = embeddingService;
        this.defaultTopK = resolveDefaultTopK(properties);
    }

    private static int resolveDefaultTopK(VectorStoreProperties properties) {
        if (properties != null && properties.topKDefault() != null && properties.topKDefault() > 0) {
            return Math.min(properties.topKDefault(), MAX_TOP_K);
        }
        return DEFAULT_TOP_K;
    }

    @Override
    public Mono<Integer> index(List<VectorDocument> documents) {
        if (documents == null || documents.isEmpty()) {
            return Mono.error(new SwValidationException("At least one document is required for indexing"));
        }
        return Flux.fromIterable(documents)
                .concatMap(this::embedDocument)
                .doOnNext(indexed -> store.put(indexed.id(), indexed))
                .count()
                .map(Long::intValue);
    }

    private Mono<IndexedVector> embedDocument(VectorDocument document) {
        if (document == null || !StringUtils.hasText(document.content())) {
            return Mono.error(new SwValidationException("document content is required"));
        }
        String id = StringUtils.hasText(document.id()) ? document.id() : UUID.randomUUID().toString();
        Map<String, Object> metadata = document.metadata() != null ? new LinkedHashMap<>(document.metadata()) : new LinkedHashMap<>();
        return embeddingService.embed(document.content())
                .map(vector -> new IndexedVector(id, document.content(), vector, metadata));
    }

    @Override
    public Mono<List<VectorSearchHit>> search(String query, int topK, String tenantId) {
        if (!StringUtils.hasText(query)) {
            return Mono.error(new SwValidationException("query is required for semantic search"));
        }
        int limit = topK > 0 ? Math.min(topK, MAX_TOP_K) : defaultTopK;
        return embeddingService.embed(query)
                .map(queryVector -> rank(queryVector, limit, tenantId));
    }

    private List<VectorSearchHit> rank(float[] queryVector, int limit, String tenantId) {
        List<VectorSearchHit> hits = new ArrayList<>();
        for (IndexedVector indexed : store.values()) {
            if (!matchesTenant(indexed.metadata(), tenantId)) {
                continue;
            }
            double score = cosineSimilarity(queryVector, indexed.vector());
            hits.add(new VectorSearchHit(indexed.id(), indexed.content(), score, indexed.metadata()));
        }
        hits.sort(Comparator.comparing(VectorSearchHit::score).reversed());
        if (hits.size() > limit) {
            return new ArrayList<>(hits.subList(0, limit));
        }
        return hits;
    }

    private boolean matchesTenant(Map<String, Object> metadata, String tenantId) {
        if (!StringUtils.hasText(tenantId)) {
            return true;
        }
        Object value = metadata.get("tenantId");
        return value != null && tenantId.trim().equalsIgnoreCase(value.toString());
    }

    private double cosineSimilarity(float[] a, float[] b) {
        if (a == null || b == null || a.length == 0 || a.length != b.length) {
            return 0.0d;
        }
        double dot = 0.0d;
        double normA = 0.0d;
        double normB = 0.0d;
        for (int i = 0; i < a.length; i++) {
            dot += (double) a[i] * b[i];
            normA += (double) a[i] * a[i];
            normB += (double) b[i] * b[i];
        }
        if (normA == 0.0d || normB == 0.0d) {
            return 0.0d;
        }
        return dot / (Math.sqrt(normA) * Math.sqrt(normB));
    }

    @Override
    public Mono<Void> delete(List<String> ids) {
        return Mono.fromRunnable(() -> {
            if (ids == null || ids.isEmpty()) {
                store.clear();
                return;
            }
            ids.forEach(store::remove);
        });
    }

    @Override
    public Mono<VectorStoreDescriptor> describe() {
        int dimensions = store.values().stream()
                .findFirst()
                .map(indexed -> indexed.vector() != null ? indexed.vector().length : 0)
                .orElse(0);
        return Mono.just(new VectorStoreDescriptor(
                "in-memory-cosine",
                "n/a",
                dimensions,
                (long) store.size(),
                true
        ));
    }

    private record IndexedVector(
            String id,
            String content,
            float[] vector,
            Map<String, Object> metadata
    ) {
    }
}
