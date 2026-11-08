package com.nexusai.platform.dto;

import java.util.List;

public record RagQueryResponse(
        String answer,
        List<Source> sources,
        Long retrievalLatencyMs,
        Long generationLatencyMs,
        Metadata metadata
) {

    public RagQueryResponse(String answer, List<Source> sources, Long retrievalLatencyMs, Long generationLatencyMs) {
        this(answer, sources, retrievalLatencyMs, generationLatencyMs, null);
    }

    public record Source(
            String documentId,
            String fileName,
            Integer page,
            String chunkId,
            Double score,
            String snippet,
            String sourceUri,
            String category,
            String tenantId,
            String contentType
    ) {
        public Source(String documentId, String fileName, Integer page, String chunkId, Double score) {
            this(documentId, fileName, page, chunkId, score, null, null, null, null, null);
        }
    }

    public record Metadata(
            Integer candidateChunksScanned,
            Integer topK,
            String queryRewrite,
            Boolean conversational,
            String reranker
    ) {
    }
}
