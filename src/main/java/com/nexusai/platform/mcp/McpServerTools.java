package com.nexusai.platform.mcp;

import org.springframework.ai.mcp.annotation.McpTool;
import org.springframework.ai.mcp.annotation.McpToolParam;
import org.springframework.stereotype.Component;

import java.time.Duration;
import java.util.LinkedHashMap;
import java.util.Map;

/**
 * Exposes the platform's demo capabilities as Model Context Protocol (MCP) tools.
 *
 * <p>Spring AI's MCP server annotation scanner auto-registers every {@code @McpTool} method
 * declared on a Spring bean, so these methods become discoverable and invocable by any
 * external MCP client connected to the {@code /mcp} streamable-HTTP endpoint.
 *
 * <p>The business logic itself is delegated to {@link McpToolRegistry} so the MCP surface
 * and the REST {@code /api/v1/mcp} surface share a single source of truth.
 */
@Component
public class McpServerTools {

    private static final Duration INVOCATION_TIMEOUT = Duration.ofSeconds(10);

    private final McpToolRegistry tools;

    public McpServerTools(McpToolRegistry tools) {
        this.tools = tools;
    }

    @McpTool(name = "calculate", description = "Evaluate a basic arithmetic expression such as (2+3)*4")
    public Map<String, Object> calculate(
            @McpToolParam(description = "arithmetic expression, e.g. (2+3)*4") String expression) {
        Map<String, String> args = new LinkedHashMap<>();
        args.put("expression", expression);
        return invoke("calculate", args);
    }

    @McpTool(name = "getCustomer", description = "Lookup a customer profile by identifier")
    public Map<String, Object> getCustomer(
            @McpToolParam(description = "customer identifier") String id) {
        Map<String, String> args = new LinkedHashMap<>();
        args.put("id", id);
        return invoke("getCustomer", args);
    }

    @McpTool(name = "searchCustomers", description = "Search customers by keyword")
    public Map<String, Object> searchCustomers(
            @McpToolParam(description = "search keyword (name or email)") String keyword,
            @McpToolParam(required = false, description = "maximum number of results (default 5, max 50)") Integer limit) {
        Map<String, String> args = new LinkedHashMap<>();
        args.put("keyword", keyword);
        args.put("limit", limit != null ? String.valueOf(limit) : null);
        return invoke("searchCustomers", args);
    }

    @McpTool(name = "searchProducts", description = "Search the product catalog by keyword")
    public Map<String, Object> searchProducts(
            @McpToolParam(description = "product search keyword") String keyword,
            @McpToolParam(required = false, description = "optional product category filter") String category) {
        Map<String, String> args = new LinkedHashMap<>();
        args.put("keyword", keyword);
        args.put("category", category);
        return invoke("searchProducts", args);
    }

    @McpTool(name = "getWeather", description = "Get the current weather for a city")
    public Map<String, Object> getWeather(
            @McpToolParam(description = "city name, e.g. London") String city) {
        Map<String, String> args = new LinkedHashMap<>();
        args.put("city", city);
        return invoke("getWeather", args);
    }

    private Map<String, Object> invoke(String toolName, Map<String, String> args) {
        Map<String, Object> result = tools.invoke(toolName, args).block(INVOCATION_TIMEOUT);
        return result != null ? result : Map.of();
    }
}
