package com.nexusai.platform.vectorstore;

import com.nexusai.platform.embedding.EmbeddingService;
import org.springframework.ai.document.Document;
import org.springframework.ai.embedding.Embedding;
import org.springframework.ai.embedding.EmbeddingModel;
import org.springframework.ai.embedding.EmbeddingRequest;
import org.springframework.ai.embedding.EmbeddingResponse;

import java.util.ArrayList;
import java.util.List;

/**
 * Adapts the platform {@link EmbeddingService} to Spring AI's {@link EmbeddingModel} so that the
 * Redis vector store computes vectors through the single, platform-wide embedding pipeline.
 *
 * <p>This keeps vector dimensions consistent with the rest of the platform (including the
 * deterministic fallback used when no provider embedding model is configured) and avoids leaking a
 * provider specific {@code EmbeddingModel} bean into the vector store wiring.</p>
 */
public class EmbeddingServiceEmbeddingModel implements EmbeddingModel {

    private final EmbeddingService embeddingService;
    private volatile Integer dimensions;

    public EmbeddingServiceEmbeddingModel(EmbeddingService embeddingService) {
        this.embeddingService = embeddingService;
    }

    @Override
    public EmbeddingResponse call(EmbeddingRequest request) {
        List<String> instructions = request.getInstructions();
        List<Embedding> embeddings = new ArrayList<>(instructions.size());
        for (int i = 0; i < instructions.size(); i++) {
            embeddings.add(new Embedding(embedBlocking(instructions.get(i)), i));
        }
        return new EmbeddingResponse(embeddings);
    }

    @Override
    public float[] embed(Document document) {
        return embedBlocking(document.getText());
    }

    @Override
    public int dimensions() {
        Integer cached = dimensions;
        if (cached == null) {
            cached = embedBlocking("dimension-probe").length;
            dimensions = cached;
        }
        return cached;
    }

    private float[] embedBlocking(String text) {
        float[] vector = embeddingService.embed(text).block();
        return vector != null ? vector : new float[0];
    }
}
