package com.nexusai.platform.vectorstore;

import com.nexusai.platform.config.VectorStoreProperties;
import com.nexusai.platform.embedding.EmbeddingService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import reactor.core.publisher.Mono;
import reactor.test.StepVerifier;

import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

class InMemorySemanticSearchServiceTest {

    private InMemorySemanticSearchService service;

    @BeforeEach
    void setUp() {
        EmbeddingService embeddingService = mock(EmbeddingService.class);
        when(embeddingService.embed(anyString()))
                .thenAnswer(invocation -> Mono.just(vectorFor(invocation.getArgument(0))));
        VectorStoreProperties properties = new VectorStoreProperties(
                false, null, null, false, null, 0, null, 0, 5, null);
        service = new InMemorySemanticSearchService(embeddingService, properties);
    }

    private static float[] vectorFor(String text) {
        String lower = text.toLowerCase();
        if (lower.contains("java")) {
            return new float[]{1f, 0f};
        }
        if (lower.contains("python")) {
            return new float[]{0f, 1f};
        }
        return new float[]{0.7071f, 0.7071f};
    }

    @Test
    @DisplayName("index stores documents and describe reports the in-memory backend")
    void indexAndDescribe() {
        StepVerifier.create(service.index(List.of(
                        new VectorDocument("d1", "Java streams", Map.of("tenantId", "acme")),
                        new VectorDocument("d2", "Python asyncio", Map.of("tenantId", "acme")))))
                .expectNext(2)
                .verifyComplete();

        StepVerifier.create(service.describe())
                .assertNext(descriptor -> {
                    assertEquals("in-memory-cosine", descriptor.backend());
                    assertEquals(2L, descriptor.documentCount());
                    assertEquals(2, descriptor.dimensions());
                })
                .verifyComplete();
    }

    @Test
    @DisplayName("search ranks the most similar document first")
    void searchRanksMostSimilarFirst() {
        service.index(List.of(
                new VectorDocument("java-doc", "Java concurrency", Map.of()),
                new VectorDocument("python-doc", "Python concurrency", Map.of()))).block();

        StepVerifier.create(service.search("java", 5, null))
                .assertNext(hits -> {
                    assertEquals(2, hits.size());
                    assertEquals("java-doc", hits.get(0).id());
                    assertTrue(hits.get(0).score() >= hits.get(1).score());
                })
                .verifyComplete();
    }

    @Test
    @DisplayName("search applies the tenant filter")
    void searchFiltersByTenant() {
        service.index(List.of(
                new VectorDocument("acme-doc", "Java for acme", Map.of("tenantId", "acme")),
                new VectorDocument("other-doc", "Java for others", Map.of("tenantId", "other")))).block();

        StepVerifier.create(service.search("java", 5, "acme"))
                .assertNext(hits -> {
                    assertEquals(1, hits.size());
                    assertEquals("acme-doc", hits.get(0).id());
                })
                .verifyComplete();
    }

    @Test
    @DisplayName("search falls back to the configured default topK when topK is not supplied")
    void searchUsesConfiguredDefaultTopK() {
        EmbeddingService embeddingService = mock(EmbeddingService.class);
        when(embeddingService.embed(anyString()))
                .thenAnswer(invocation -> Mono.just(vectorFor(invocation.getArgument(0))));
        VectorStoreProperties properties = new VectorStoreProperties(
                false, null, null, false, null, 0, null, 0, 1, null);
        InMemorySemanticSearchService configured = new InMemorySemanticSearchService(embeddingService, properties);
        configured.index(List.of(
                new VectorDocument("java-1", "Java one", Map.of()),
                new VectorDocument("java-2", "Java two", Map.of()))).block();

        StepVerifier.create(configured.search("java", 0, null))
                .assertNext(hits -> assertEquals(1, hits.size()))
                .verifyComplete();
    }

    @Test
    @DisplayName("index rejects an empty document list")
    void indexRejectsEmptyList() {
        StepVerifier.create(service.index(List.of()))
                .expectErrorMatches(throwable -> throwable.getMessage().contains("At least one document"))
                .verify();
    }

    @Test
    @DisplayName("search rejects a blank query")
    void searchRejectsBlankQuery() {
        StepVerifier.create(service.search("  ", 5, null))
                .expectError().verify();
    }

    @Test
    @DisplayName("delete with explicit ids removes only those documents")
    void deleteRemovesIdentifiedDocuments() {
        service.index(List.of(
                new VectorDocument("keep", "Java", Map.of()),
                new VectorDocument("drop", "Python", Map.of()))).block();

        StepVerifier.create(service.delete(List.of("drop")))
                .verifyComplete();

        StepVerifier.create(service.describe())
                .assertNext(descriptor -> assertEquals(1L, descriptor.documentCount()))
                .verifyComplete();
    }
}
