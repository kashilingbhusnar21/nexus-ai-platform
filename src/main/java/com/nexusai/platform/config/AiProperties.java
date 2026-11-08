package com.nexusai.platform.config;

import org.springframework.boot.context.properties.ConfigurationProperties;

@ConfigurationProperties(prefix = "ai")
public record AiProperties(
        String provider,
        Chat chat
) {
    public record Chat(
            String model,
            Double temperature,
            Integer maxTokens,
            Long timeoutMs,
            Integer maxToolCallsPerRequest
    ) {}
}
