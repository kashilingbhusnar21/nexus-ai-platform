package com.nexusai.platform.embedding;

import com.nexusai.platform.config.AiProperties;
import com.nexusai.platform.exception.ErrorCode;
import com.nexusai.platform.exception.SwBpmJsonApiException;
import com.nexusai.platform.exception.SwValidationException;
import lombok.extern.slf4j.Slf4j;
import org.springframework.ai.embedding.EmbeddingModel;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.stereotype.Service;
import org.springframework.util.StringUtils;
import reactor.core.publisher.Mono;
import reactor.core.scheduler.Schedulers;

import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.HexFormat;
import java.util.List;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ConcurrentMap;

@Slf4j
@Service
public class EmbeddingService {

    private static final int MAX_TEXT_LENGTH = 80_000;
    private static final long CACHE_TTL_SECONDS = 3600L;

    private final ObjectProvider<EmbeddingModel> embeddingModelProvider;
    private final AiProperties aiProperties;
    private final ConcurrentMap<String, CachedEntry> cache = new ConcurrentHashMap<>();

    public EmbeddingService(ObjectProvider<EmbeddingModel> embeddingModelProvider, AiProperties aiProperties) {
        this.embeddingModelProvider = embeddingModelProvider;
        this.aiProperties = aiProperties;
    }

    public Mono<float[]> embed(String text) {
        if (!StringUtils.hasText(text)) {
            return Mono.error(new SwValidationException("text is required for embedding"));
        }
        String trimmed = text.trim();
        if (trimmed.length() > MAX_TEXT_LENGTH) {
            return Mono.error(new SwValidationException("text exceeds max embedding length " + MAX_TEXT_LENGTH));
        }
        String key = cacheKey(trimmed);
        CachedEntry existing = cache.get(key);
        long now = System.currentTimeMillis();
        if (existing != null && (now - existing.createdAtMs()) < CACHE_TTL_SECONDS * 1000L) {
            return Mono.just(existing.vector());
        }
        return Mono.fromCallable(() -> {
            EmbeddingModel model = embeddingModelProvider.getIfAvailable();
            if (model == null) {
                return fallbackEmbedding(trimmed);
            }
            try {
                float[] out = model.embed(trimmed);
                if (out == null) return fallbackEmbedding(trimmed);
                cache.put(key, new CachedEntry(out, now));
                return out;
            } catch (Exception e) {
                log.warn("Embedding model call failed, using deterministic fallback. cause={}", e.getMessage());
                return fallbackEmbedding(trimmed);
            }
        }).subscribeOn(Schedulers.boundedElastic())
                .onErrorMap(e -> !(e instanceof SwBpmJsonApiException),
                        e -> new SwBpmJsonApiException(ErrorCode.LLM_FAILURE, "Embedding failed: " + e.getMessage(), e) {
                        });
    }

    public Mono<EmbeddingMetadata> metadata() {
        EmbeddingModel model = embeddingModelProvider.getIfAvailable();
        String modelName = model != null && aiProperties.chat() != null ? aiProperties.chat().model() : "fallback";
        return Mono.just(new EmbeddingMetadata(
                modelName,
                model != null ? "spring-ai" : "deterministic-fallback",
                model != null ? 768 : 64,
                MAX_TEXT_LENGTH,
                true,
                CACHE_TTL_SECONDS
        ));
    }

    public record EmbeddingMetadata(
            String model,
            String backend,
            Integer dimensions,
            Integer maxInputLength,
            Boolean cacheEnabled,
            Long cacheTtlSeconds
    ) {
    }

    private float[] fallbackEmbedding(String text) {
        int dim = 64;
        float[] v = new float[dim];
        byte[] seed = deterministicHash(text);
        for (int i = 0; i < dim; i++) {
            int b1 = Byte.toUnsignedInt(seed[i % seed.length]);
            int b2 = Byte.toUnsignedInt(seed[(i * 3 + 1) % seed.length]);
            int combined = (b1 * 131 + b2 * 17 + i * 7) & 0xFF;
            v[i] = ((combined / 255.0f) * 2.0f) - 1.0f;
        }
        float norm = 0.0f;
        for (float x : v) norm += x * x;
        norm = (float) Math.sqrt(norm) + 1e-9f;
        for (int i = 0; i < dim; i++) v[i] = v[i] / norm;
        cache.put(cacheKey(text), new CachedEntry(v, System.currentTimeMillis()));
        return v;
    }

    private static String cacheKey(String text) {
        return HexFormat.of().formatHex(deterministicHash(text));
    }

    private static byte[] deterministicHash(String text) {
        try {
            MessageDigest d = MessageDigest.getInstance("SHA-256");
            return d.digest(text.getBytes(java.nio.charset.StandardCharsets.UTF_8));
        } catch (NoSuchAlgorithmException e) {
            throw new RuntimeException(e);
        }
    }

    private record CachedEntry(float[] vector, long createdAtMs) {
    }
}
