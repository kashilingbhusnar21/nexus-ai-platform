package com.nexusai.platform.mcp;

import com.nexusai.platform.exception.SwResourceNotFoundException;
import org.springframework.stereotype.Component;

import java.time.LocalDate;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

@Component
public class McpResourceRegistry {

    private final Map<String, ResourceSpec> resources = new LinkedHashMap<>();

    public McpResourceRegistry() {
        register(new ResourceSpec(
                "customer://{id}",
                "Customer profile by id",
                "application/json",
                params -> Map.of(
                        "id", params.getOrDefault("id", "unknown"),
                        "name", "Customer " + params.getOrDefault("id", "unknown"),
                        "tier", "PREMIUM",
                        "source", "mcp-resource"
                )
        ));
        register(new ResourceSpec(
                "product://{id}",
                "Product details by id",
                "application/json",
                params -> Map.of(
                        "id", params.getOrDefault("id", "unknown"),
                        "name", "Product " + params.getOrDefault("id", "unknown"),
                        "price", 49.99d,
                        "currency", "USD"
                )
        ));
        register(new ResourceSpec(
                "documentation://spring-ai",
                "Spring AI reference documentation entrypoint",
                "text/markdown",
                params -> {
                    String md = """
                            # Spring AI Reference
                            
                            ## ChatClient
                            Use ChatClient.Builder to create requests.
                            
                            ## RAG Pipeline
                            Document -> Splitter -> Embedding -> VectorStore -> Retrieval -> Prompt -> LLM
                            
                            ## Tool Calling
                            Annotate methods with @Tool and @ToolParam.
                            """;
                    return Map.of("format", "markdown", "content", md,
                            "updatedAt", LocalDate.now().toString());
                }
        ));
    }

    private void register(ResourceSpec spec) {
        resources.put(spec.uriTemplate(), spec);
    }

    public List<ResourceSpec> list() {
        return List.copyOf(resources.values());
    }

    public ResourceSpec find(String uriTemplate) {
        return resources.get(uriTemplate);
    }

    public Object resolve(String uriTemplate, Map<String, String> params) {
        ResourceSpec spec = resources.get(uriTemplate);
        if (spec == null) {
            throw new SwResourceNotFoundException("Unknown MCP resource: " + uriTemplate);
        }
        return spec.resolver().apply(params != null ? params : Map.of());
    }

    public record ResourceSpec(
            String uriTemplate,
            String description,
            String mimeType,
            java.util.function.Function<Map<String, String>, Object> resolver
    ) {
    }
}
