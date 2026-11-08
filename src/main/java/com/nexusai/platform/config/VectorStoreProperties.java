package com.nexusai.platform.config;

import org.springframework.boot.context.properties.ConfigurationProperties;

import java.util.List;

@ConfigurationProperties(prefix = "vectorstore.redis")
public record VectorStoreProperties(
        boolean enabled,
        String indexName,
        String prefix,
        boolean initializeSchema,
        String host,
        int port,
        String password,
        int database,
        Integer topKDefault,
        List<String> metadataFields
) {
}
