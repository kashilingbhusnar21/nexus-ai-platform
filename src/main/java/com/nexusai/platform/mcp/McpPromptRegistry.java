package com.nexusai.platform.mcp;

import org.springframework.stereotype.Component;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

@Component
public class McpPromptRegistry {

    private final Map<String, PromptSpec> prompts = new LinkedHashMap<>();

    public McpPromptRegistry() {
        register(new PromptSpec(
                "customer-summary",
                "Generate a concise customer summary",
                Map.of("customerId", "id of the customer to summarize"),
                (vars) -> """
                        Generate a concise customer summary for customer id={customerId}.
                        Include name, tier, recent activity, and any notable flags.
                        Keep it under 120 words.
                        """.replace("{customerId}", vars != null && vars.get("customerId") != null ? vars.get("customerId") : "")
        ));
        register(new PromptSpec(
                "product-analysis",
                "Analyze a product using structured bullet points",
                Map.of("productId", "id of the product to analyze", "audience", "target audience (optional)"),
                (vars) -> {
                    String id = vars != null && vars.get("productId") != null ? vars.get("productId") : "";
                    String audience = vars != null && vars.get("audience") != null ? vars.get("audience") : "general";
                    return """
                            Product analysis for productId={productId}.
                            Audience: {audience}.
                            Provide:
                            - Positioning and differentiators
                            - Strengths and weaknesses
                            - Recommended pricing adjustments
                            - Next-best actions for the product team.
                            """.replace("{productId}", id).replace("{audience}", audience);
                }
        ));
        register(new PromptSpec(
                "technical-analysis",
                "Technical analysis of a feature request or issue",
                Map.of("description", "feature/issue description", "constraints", "technical constraints (optional)"),
                (vars) -> {
                    String d = vars != null && vars.get("description") != null ? vars.get("description") : "";
                    String c = vars != null && vars.get("constraints") != null ? vars.get("constraints") : "none";
                    return """
                            Perform a technical analysis:
                            Description: {description}
                            Constraints: {constraints}
                            Produce:
                            1. Requirements breakdown
                            2. Risks
                            3. Test strategy
                            4. Rollback plan
                            """.replace("{description}", d).replace("{constraints}", c);
                }
        ));
    }

    private void register(PromptSpec spec) {
        prompts.put(spec.name(), spec);
    }

    public List<PromptSpec> list() {
        return List.copyOf(prompts.values());
    }

    public PromptSpec find(String name) {
        return prompts.get(name);
    }

    public String resolve(String name, Map<String, String> variables) {
        PromptSpec spec = prompts.get(name);
        if (spec == null) {
            throw new IllegalArgumentException("Unknown MCP prompt: " + name);
        }
        return spec.renderer().apply(variables);
    }

    public record PromptSpec(
            String name,
            String description,
            Map<String, String> arguments,
            java.util.function.Function<Map<String, String>, String> renderer
    ) {
    }
}
