package com.nexusai.platform.mcp;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;

/**
 * Unit tests for the MCP server surface.
 *
 * <p>Spring AI's MCP annotation scanner registers {@code @McpTool}/{@code @McpResource}/
 * {@code @McpPrompt} methods via reflection and binds arguments by name/position. The
 * annotated methods are plain Java methods, so they can be invoked directly here to verify
 * the delegation to the shared registries and the shape of the returned payloads.
 */
class McpServerComponentsTest {

    private McpServerTools tools;
    private McpServerResources resources;
    private McpServerPrompts prompts;

    @BeforeEach
    void setup() {
        tools = new McpServerTools(new McpToolRegistry());
        resources = new McpServerResources(new McpResourceRegistry());
        prompts = new McpServerPrompts(new McpPromptRegistry());
    }

    @Test
    @DisplayName("calculate evaluates expression and returns numeric result")
    void calculateReturnsNumericResult() {
        Map<String, Object> result = tools.calculate("(2+3)*4");
        assertNotNull(result);
        assertEquals("(2+3)*4", result.get("expression"));
        assertEquals(20.0, ((Number) result.get("result")).doubleValue(), 0.0001);
    }

    @Test
    @DisplayName("getCustomer returns profile for the requested id")
    void getCustomerReturnsProfile() {
        Map<String, Object> result = tools.getCustomer("42");
        assertEquals("42", result.get("id"));
        assertEquals("Customer 42", result.get("name"));
        assertEquals("PREMIUM", result.get("tier"));
    }

    @Test
    @DisplayName("searchCustomers honors the requested limit")
    void searchCustomersHonorsLimit() {
        Map<String, Object> result = tools.searchCustomers("Alice", 3);
        assertEquals("Alice", result.get("keyword"));
        @SuppressWarnings("unchecked")
        List<Map<String, Object>> rows = (List<Map<String, Object>>) result.get("results");
        assertEquals(3, rows.size());
    }

    @Test
    @DisplayName("searchCustomers defaults to 5 results when limit is null")
    void searchCustomersDefaultsLimit() {
        Map<String, Object> result = tools.searchCustomers("Bob", null);
        @SuppressWarnings("unchecked")
        List<Map<String, Object>> rows = (List<Map<String, Object>>) result.get("results");
        assertEquals(5, rows.size());
    }

    @Test
    @DisplayName("searchProducts returns a non-empty product list")
    void searchProductsReturnsProducts() {
        Map<String, Object> result = tools.searchProducts("Widget", null);
        assertEquals("Widget", result.get("keyword"));
        @SuppressWarnings("unchecked")
        List<Map<String, Object>> products = (List<Map<String, Object>>) result.get("products");
        assertFalse(products.isEmpty());
    }

    @Test
    @DisplayName("getWeather returns the requested city")
    void getWeatherReturnsCity() {
        Map<String, Object> result = tools.getWeather("London");
        assertEquals("London", result.get("city"));
        assertNotNull(result.get("condition"));
    }

    @Test
    @DisplayName("customer resource serializes the resolved profile as JSON")
    void customerResourceReturnsJson() {
        String json = resources.customer("7");
        assertNotNull(json);
        assertTrue(json.contains("\"id\":\"7\""), "JSON should contain resolved id: " + json);
    }

    @Test
    @DisplayName("product resource serializes the resolved product as JSON")
    void productResourceReturnsJson() {
        String json = resources.product("9");
        assertNotNull(json);
        assertTrue(json.contains("\"id\":\"9\""), "JSON should contain resolved id: " + json);
    }

    @Test
    @DisplayName("documentation resource returns markdown content")
    void documentationResourceReturnsMarkdown() {
        String markdown = resources.documentation();
        assertNotNull(markdown);
        assertTrue(markdown.contains("Spring AI Reference"),
                "documentation should contain the reference heading: " + markdown);
    }

    @Test
    @DisplayName("customer-summary prompt injects the customerId argument")
    void customerSummaryPromptInjectsArgument() {
        String rendered = prompts.customerSummary("C-100");
        assertTrue(rendered.contains("customer id=C-100"), "prompt should contain injected id: " + rendered);
    }

    @Test
    @DisplayName("product-analysis prompt injects productId and audience arguments")
    void productAnalysisPromptInjectsArguments() {
        String rendered = prompts.productAnalysis("P-1", "developers");
        assertTrue(rendered.contains("productId=P-1"), "prompt should contain productId: " + rendered);
        assertTrue(rendered.contains("Audience: developers"), "prompt should contain audience: " + rendered);
    }

    @Test
    @DisplayName("technical-analysis prompt injects description and constraints arguments")
    void technicalAnalysisPromptInjectsArguments() {
        String rendered = prompts.technicalAnalysis("Add caching", "must be fast");
        assertTrue(rendered.contains("Description: Add caching"), "prompt should contain description: " + rendered);
        assertTrue(rendered.contains("Constraints: must be fast"), "prompt should contain constraints: " + rendered);
    }
}
