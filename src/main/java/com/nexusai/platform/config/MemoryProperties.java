package com.nexusai.platform.config;

import org.springframework.boot.context.properties.ConfigurationProperties;

@ConfigurationProperties(prefix = "ai.memory")
public record MemoryProperties(
        Integer maxMessages,
        Long ttlSeconds
) {
}
