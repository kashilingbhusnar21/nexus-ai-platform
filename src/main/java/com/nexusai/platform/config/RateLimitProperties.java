package com.nexusai.platform.config;

import org.springframework.boot.context.properties.ConfigurationProperties;

@ConfigurationProperties(prefix = "rate-limit")
public record RateLimitProperties(
        Chat chat,
        Rag rag,
        Embeddings embeddings,
        Integer defaultsRequestsPerMinute
) {
    public record Chat(Integer requestsPerMinute) {}
    public record Rag(Integer requestsPerMinute) {}
    public record Embeddings(Integer requestsPerMinute) {}
}
