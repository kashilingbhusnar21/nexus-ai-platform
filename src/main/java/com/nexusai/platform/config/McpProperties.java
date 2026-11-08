package com.nexusai.platform.config;

import org.springframework.boot.context.properties.ConfigurationProperties;

import java.util.List;

@ConfigurationProperties(prefix = "mcp")
public record McpProperties(
        List<Server> servers
) {

    public record Server(
            String name,
            String url,
            Long timeoutMs
    ) {
    }
}
