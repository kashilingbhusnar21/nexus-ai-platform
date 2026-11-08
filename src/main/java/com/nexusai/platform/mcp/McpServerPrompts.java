package com.nexusai.platform.mcp;

import org.springframework.ai.mcp.annotation.McpArg;
import org.springframework.ai.mcp.annotation.McpPrompt;
import org.springframework.stereotype.Component;

import java.util.LinkedHashMap;
import java.util.Map;

/**
 * Exposes the platform's reusable prompt templates as Model Context Protocol (MCP)
 * prompts.
 *
 * <p>Spring AI's MCP server annotation scanner auto-registers every {@code @McpPrompt}
 * method declared on a Spring bean. Each {@code @McpArg} parameter is resolved from the
 * prompt arguments supplied by the MCP client.
 *
 * <p>Rendering is delegated to {@link McpPromptRegistry} so that MCP prompts and the REST
 * {@code /api/v1/mcp} prompts share the same templates.
 */
@Component
public class McpServerPrompts {

    private final McpPromptRegistry prompts;

    public McpServerPrompts(McpPromptRegistry prompts) {
        this.prompts = prompts;
    }

    @McpPrompt(name = "customer-summary", title = "Customer summary",
            description = "Generate a concise customer summary")
    public String customerSummary(
            @McpArg(name = "customerId", description = "id of the customer to summarize", required = true) String customerId) {
        return prompts.resolve("customer-summary", Map.of("customerId", customerId == null ? "" : customerId));
    }

    @McpPrompt(name = "product-analysis", title = "Product analysis",
            description = "Analyze a product using structured bullet points")
    public String productAnalysis(
            @McpArg(name = "productId", description = "id of the product to analyze", required = true) String productId,
            @McpArg(name = "audience", description = "target audience (optional)", required = false) String audience) {
        Map<String, String> variables = new LinkedHashMap<>();
        variables.put("productId", productId);
        variables.put("audience", audience);
        return prompts.resolve("product-analysis", variables);
    }

    @McpPrompt(name = "technical-analysis", title = "Technical analysis",
            description = "Technical analysis of a feature request or issue")
    public String technicalAnalysis(
            @McpArg(name = "description", description = "feature or issue description", required = true) String description,
            @McpArg(name = "constraints", description = "technical constraints (optional)", required = false) String constraints) {
        Map<String, String> variables = new LinkedHashMap<>();
        variables.put("description", description);
        variables.put("constraints", constraints);
        return prompts.resolve("technical-analysis", variables);
    }
}
