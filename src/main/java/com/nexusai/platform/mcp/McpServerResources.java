package com.nexusai.platform.mcp;

import com.fasterxml.jackson.databind.ObjectMapper;
import org.springframework.ai.mcp.annotation.McpResource;
import org.springframework.stereotype.Component;

import java.util.Collections;
import java.util.Map;

/**
 * Exposes the platform's demo data as Model Context Protocol (MCP) resources.
 *
 * <p>Spring AI's MCP server annotation scanner auto-registers every {@code @McpResource}
 * method declared on a Spring bean. URI template variables (for example {@code {id}} in
 * {@code customer://{id}}) are bound positionally to the trailing {@link String}
 * parameters of the annotated method.
 *
 * <p>The resolved values come from {@link McpResourceRegistry} so the MCP surface and the
 * REST {@code /api/v1/mcp} surface stay consistent.
 */
@Component
public class McpServerResources {

    private static final ObjectMapper OBJECT_MAPPER = new ObjectMapper();

    private final McpResourceRegistry resources;

    public McpServerResources(McpResourceRegistry resources) {
        this.resources = resources;
    }

    @McpResource(name = "customer", title = "Customer profile", uri = "customer://{id}",
            description = "Customer profile looked up by identifier", mimeType = "application/json")
    public String customer(String id) {
        return toJson(resources.resolve("customer://{id}", Collections.singletonMap("id", id)));
    }

    @McpResource(name = "product", title = "Product details", uri = "product://{id}",
            description = "Product details looked up by identifier", mimeType = "application/json")
    public String product(String id) {
        return toJson(resources.resolve("product://{id}", Collections.singletonMap("id", id)));
    }

    @McpResource(name = "spring-ai-documentation", title = "Spring AI reference documentation",
            uri = "documentation://spring-ai",
            description = "Spring AI reference documentation entrypoint", mimeType = "text/markdown")
    public String documentation() {
        Object resolved = resources.resolve("documentation://spring-ai", Map.of());
        if (resolved instanceof Map<?, ?> map && map.get("content") != null) {
            return String.valueOf(map.get("content"));
        }
        return toJson(resolved);
    }

    private String toJson(Object value) {
        try {
            return OBJECT_MAPPER.writeValueAsString(value);
        } catch (Exception e) {
            return String.valueOf(value);
        }
    }
}
