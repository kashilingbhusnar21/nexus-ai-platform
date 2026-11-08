package com.nexusai.platform.config;

import org.springframework.boot.context.properties.ConfigurationProperties;

@ConfigurationProperties(prefix = "rag")
public record RagProperties(
        Chunking chunking,
        Integer topKDefault,
        Ingest ingest,
        Advanced advanced
) {

    public record Chunking(
            int chunkSize,
            int overlap,
            String splitter
    ) {
    }

    public record Ingest(
            long maxFileSizeBytes,
            java.util.List<String> allowedContentTypes
    ) {
    }

    public record Advanced(
            boolean queryRewriteEnabled,
            boolean multiQueryEnabled,
            int multiQueryCount,
            boolean rerankEnabled,
            String reranker,
            int rerankTopN,
            boolean contextCompressionEnabled,
            int contextCompressionTargetChars,
            boolean conversationalEnabled
    ) {
        public Advanced(boolean queryRewriteEnabled, boolean multiQueryEnabled, int multiQueryCount,
                        boolean rerankEnabled, String reranker, int rerankTopN,
                        boolean contextCompressionEnabled, int contextCompressionTargetChars,
                        boolean conversationalEnabled) {
            this.queryRewriteEnabled = queryRewriteEnabled;
            this.multiQueryEnabled = multiQueryEnabled;
            this.multiQueryCount = multiQueryCount > 0 ? multiQueryCount : 3;
            this.rerankEnabled = rerankEnabled;
            this.reranker = reranker;
            this.rerankTopN = rerankTopN > 0 ? rerankTopN : 10;
            this.contextCompressionEnabled = contextCompressionEnabled;
            this.contextCompressionTargetChars = contextCompressionTargetChars > 0 ? contextCompressionTargetChars : 4000;
            this.conversationalEnabled = conversationalEnabled;
        }
    }
}
