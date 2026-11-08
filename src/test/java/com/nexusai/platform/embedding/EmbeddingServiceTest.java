package com.nexusai.platform.embedding;

import com.nexusai.platform.config.AiProperties;
import com.nexusai.platform.exception.SwValidationException;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.ai.embedding.EmbeddingModel;
import org.springframework.beans.factory.ObjectProvider;
import reactor.test.StepVerifier;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

class EmbeddingServiceTest {

    private EmbeddingService service;

    @BeforeEach
    @SuppressWarnings("unchecked")
    void setUp() {
        ObjectProvider<EmbeddingModel> provider = mock(ObjectProvider.class);
        when(provider.getIfAvailable()).thenReturn(null);
        AiProperties aiProperties = new AiProperties(
                "google-genai",
                new AiProperties.Chat("gemini-2.0-flash", 0.7d, 2048, 30000L, 5));
        service = new EmbeddingService(provider, aiProperties);
    }

    @Test
    @DisplayName("blank text yields a validation error")
    void blankTextYieldsError() {
        StepVerifier.create(service.embed("   "))
                .expectError(SwValidationException.class)
                .verify();
    }

    @Test
    @DisplayName("deterministic fallback returns a non-null 64-dim L2-normalized vector")
    void fallbackProducesNormalizedVector() {
        float[] vector = service.embed("x").block();

        assertNotNull(vector);
        assertEquals(64, vector.length);

        double sumSquares = 0.0d;
        for (float v : vector) {
            sumSquares += (double) v * v;
        }
        double norm = Math.sqrt(sumSquares);
        assertTrue(Math.abs(norm - 1.0d) < 1e-3d,
                "expected L2 norm ~= 1.0 but was " + norm);
    }

    @Test
    @DisplayName("repeat calls for the same text return the same fallback vector")
    void fallbackIsDeterministicAndCached() {
        float[] first = service.embed("x").block();
        float[] second = service.embed("x").block();

        assertNotNull(first);
        assertNotNull(second);
        assertArrayEquals(first, second, 0.0f);
    }

    @Test
    @DisplayName("metadata reports deterministic fallback backend and 64 dimensions without a model")
    void metadataReportsFallbackBackend() {
        EmbeddingService.EmbeddingMetadata metadata = service.metadata().block();

        assertNotNull(metadata);
        assertEquals("deterministic-fallback", metadata.backend());
        assertEquals(64, metadata.dimensions());
    }
}
