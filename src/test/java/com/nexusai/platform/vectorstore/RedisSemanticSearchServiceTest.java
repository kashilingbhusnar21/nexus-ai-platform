package com.nexusai.platform.vectorstore;

import com.nexusai.platform.config.VectorStoreProperties;
import com.nexusai.platform.embedding.EmbeddingService;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.testcontainers.containers.GenericContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.utility.DockerImageName;
import reactor.core.publisher.Mono;
import reactor.test.StepVerifier;

import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

/**
 * Integration test for the Redis (RediSearch) backed vector store against a real Redis Stack
 * container. Skipped automatically when Docker is not available.
 */
@Testcontainers(disabledWithoutDocker = true)
class RedisSemanticSearchServiceTest {

    @Container
    static final GenericContainer<?> REDIS =
            new GenericContainer<>(DockerImageName.parse("redis/redis-stack-server:7.4.0-v1"))
                    .withExposedPorts(6379);

    private static RedisSemanticSearchService service;

    @BeforeAll
    static void createService() {
        EmbeddingService embeddingService = mock(EmbeddingService.class);
        when(embeddingService.embed(anyString()))
                .thenAnswer(invocation -> Mono.just(vectorFor(invocation.getArgument(0))));

        VectorStoreProperties properties = new VectorStoreProperties(
                true, "it-index", "it-doc:", true,
                REDIS.getHost(), REDIS.getFirstMappedPort(), "", 0, 5,
                List.of("tenantId", "category"));
        service = new RedisSemanticSearchService(embeddingService, properties);
    }

    @BeforeEach
    void clearStore() {
        service.delete(null).block();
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
    @DisplayName("indexes documents in Redis and describes the redis backend")
    void indexAndDescribe() {
        StepVerifier.create(service.index(List.of(
                        new VectorDocument("d1", "Java streams", Map.of("tenantId", "acme")),
                        new VectorDocument("d2", "Python asyncio", Map.of("tenantId", "acme")))))
                .expectNext(2)
                .verifyComplete();

        StepVerifier.create(service.describe())
                .assertNext(descriptor -> {
                    assertEquals("redis-vector-store", descriptor.backend());
                    assertEquals("it-index", descriptor.indexName());
                    assertEquals(2, descriptor.dimensions());
                    assertEquals(2L, descriptor.documentCount());
                })
                .verifyComplete();
    }

    @Test
    @DisplayName("semantic search returns the closest document first")
    void searchReturnsClosestDocument() {
        service.index(List.of(
                new VectorDocument("java-doc", "Java concurrency", Map.of("tenantId", "acme")),
                new VectorDocument("python-doc", "Python concurrency", Map.of("tenantId", "acme")))).block();

        StepVerifier.create(service.search("java", 5, null))
                .assertNext(hits -> {
                    assertEquals(2, hits.size());
                    assertEquals("java-doc", hits.get(0).id());
                    assertTrue(hits.get(0).score() >= hits.get(1).score());
                })
                .verifyComplete();
    }

    @Test
    @DisplayName("tenant metadata filter restricts results to a single tenant")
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
}
