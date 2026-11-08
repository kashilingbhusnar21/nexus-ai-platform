package com.nexusai.platform.mcp;

import com.nexusai.platform.exception.SwValidationException;
import org.springframework.stereotype.Component;
import org.springframework.util.StringUtils;
import reactor.core.publisher.Mono;
import reactor.core.scheduler.Schedulers;

import java.time.LocalDate;
import java.time.ZoneOffset;
import java.time.format.DateTimeFormatter;
import java.util.LinkedHashMap;
import java.util.Map;

@Component
public class McpToolRegistry {

    private final Map<String, ToolSpec> tools = new LinkedHashMap<>();

    public McpToolRegistry() {
        register(new ToolSpec(
                "calculate",
                "Evaluate a basic arithmetic expression",
                Map.of("expression", new ToolParam("string", "arithmetic expression, e.g. (2+3)*4", true)),
                ctx -> {
                    String expr = ctx.arg("expression");
                    if (!StringUtils.hasText(expr)) {
                        throw new SwValidationException("expression is required");
                    }
                    double result = safeEval(expr.trim());
                    return Mono.just(Map.of("expression", expr.trim(), "result", result));
                }
        ));
        register(new ToolSpec(
                "getCustomer",
                "Lookup customer by id",
                Map.of("id", new ToolParam("string", "customer identifier", true)),
                ctx -> {
                    String id = ctx.arg("id");
                    if (!StringUtils.hasText(id)) {
                        throw new SwValidationException("customer id is required");
                    }
                    return Mono.just(Map.of(
                            "id", id.trim(),
                            "name", "Customer " + id.trim(),
                            "tier", "PREMIUM",
                            "email", "customer." + id.trim().toLowerCase() + "@example.com",
                            "createdAt", LocalDate.now(ZoneOffset.UTC).minusYears(2).format(DateTimeFormatter.ISO_LOCAL_DATE)
                    ));
                }
        ));
        register(new ToolSpec(
                "searchCustomers",
                "Search customers by keyword",
                Map.of("keyword", new ToolParam("string", "search keyword (name/email)", true),
                        "limit", new ToolParam("integer", "max results, default 5", false)),
                ctx -> {
                    String keyword = ctx.arg("keyword");
                    String limitStr = ctx.arg("limit");
                    int limit = 5;
                    if (StringUtils.hasText(limitStr)) {
                        try { limit = Math.max(1, Math.min(50, Integer.parseInt(limitStr.trim()))); } catch (Exception ignore) {}
                    }
                    if (!StringUtils.hasText(keyword)) {
                        throw new SwValidationException("keyword is required for customer search");
                    }
                    java.util.List<Map<String, Object>> rows = new java.util.ArrayList<>();
                    for (int i = 1; i <= limit; i++) {
                        rows.add(Map.of(
                                "id", "CUS-" + i,
                                "name", keyword.trim() + " Match " + i,
                                "tier", i % 2 == 0 ? "PREMIUM" : "STANDARD"
                        ));
                    }
                    return Mono.just(Map.of("keyword", keyword.trim(), "results", rows));
                }
        ));
        register(new ToolSpec(
                "searchProducts",
                "Search product catalog",
                Map.of("keyword", new ToolParam("string", "product search keyword", true),
                        "category", new ToolParam("string", "optional category filter", false)),
                ctx -> {
                    String keyword = ctx.arg("keyword");
                    String category = ctx.arg("category");
                    if (!StringUtils.hasText(keyword)) {
                        throw new SwValidationException("keyword is required for product search");
                    }
                    if (StringUtils.hasText(category)) {
                        return Mono.just(Map.of(
                                "keyword", keyword.trim(),
                                "category", category.trim(),
                                "products", java.util.List.of(
                                        Map.of("id", "PRD-1", "name", keyword.trim() + " Standard", "price", 29.99d, "inStock", true),
                                        Map.of("id", "PRD-2", "name", keyword.trim() + " Pro", "price", 79.99d, "inStock", true),
                                        Map.of("id", "PRD-3", "name", keyword.trim() + " Lite", "price", 12.50d, "inStock", false)
                                )
                        ));
                    }
                    return Mono.just(Map.of(
                            "keyword", keyword.trim(),
                            "products", java.util.List.of(
                                    Map.of("id", "PRD-1", "name", keyword.trim() + " Standard", "price", 29.99d, "inStock", true),
                                    Map.of("id", "PRD-2", "name", keyword.trim() + " Pro", "price", 79.99d, "inStock", true),
                                    Map.of("id", "PRD-3", "name", keyword.trim() + " Lite", "price", 12.50d, "inStock", false)
                            )
                    ));
                }
        ));
        register(new ToolSpec(
                "getWeather",
                "Get current weather for a city",
                Map.of("city", new ToolParam("string", "city name, e.g. London", true)),
                ctx -> {
                    String city = ctx.arg("city");
                    if (!StringUtils.hasText(city)) {
                        throw new SwValidationException("city is required for weather");
                    }
                    String clean = city.trim();
                    int seed = Math.abs(clean.hashCode()) % 40;
                    return Mono.just(Map.of(
                            "city", clean,
                            "temperatureC", (double) (5 + seed),
                            "condition", (seed > 25 ? "sunny" : (seed > 12 ? "cloudy" : "rainy")),
                            "humidityPct", 40 + (seed % 40)
                    ));
                }
        ));
    }

    private void register(ToolSpec spec) {
        tools.put(spec.name(), spec);
    }

    public java.util.List<ToolSpec> list() {
        return java.util.List.copyOf(tools.values());
    }

    public boolean exists(String name) {
        return name != null && tools.containsKey(name);
    }

    public Mono<Map<String, Object>> invoke(String name, Map<String, String> args) {
        ToolSpec spec = tools.get(name);
        if (spec == null) {
            return Mono.error(new SwValidationException("Unknown MCP tool: " + name));
        }
        return Mono.fromCallable(() -> spec.handler())
                .subscribeOn(Schedulers.boundedElastic())
                .flatMap(h -> h.apply(new DefaultInvocationContext(args)));
    }

    static double safeEval(String expr) {
        try {
            String sanitized = expr.replaceAll("[^0-9+\\-*/().\\s]", "");
            if (sanitized.isBlank()) throw new SwValidationException("expression contains no valid tokens");
            return new Object() {
                int pos = -1, ch;
                void nextChar() { ch = (++pos < sanitized.length()) ? sanitized.charAt(pos) : -1; }
                boolean eat(int c) { while (ch == ' ') nextChar(); if (ch == c) { nextChar(); return true; } return false; }
                double parse() { nextChar(); double x = parseExpression(); if (pos < sanitized.length()) throw new RuntimeException("Unexpected: " + (char) ch); return x; }
                double parseExpression() { double x = parseTerm(); for (;;) { if (eat('+')) x += parseTerm(); else if (eat('-')) x -= parseTerm(); else return x; } }
                double parseTerm() { double x = parseFactor(); for (;;) { if (eat('*')) x *= parseFactor(); else if (eat('/')) x /= parseFactor(); else return x; } }
                double parseFactor() { if (eat('+')) return parseFactor(); if (eat('-')) return -parseFactor(); double x; int startPos = pos; if (eat('(')) { x = parseExpression(); eat(')'); } else if ((ch >= '0' && ch <= '9') || ch == '.') { while ((ch >= '0' && ch <= '9') || ch == '.') nextChar(); x = Double.parseDouble(sanitized.substring(startPos, pos)); } else { throw new RuntimeException("Unexpected: " + (char) ch); } return x; }
            }.parse();
        } catch (Exception e) {
            throw new SwValidationException("Invalid arithmetic expression: " + e.getMessage());
        }
    }

    public interface InvocationContext {
        String arg(String name);
    }

    public record ToolParam(String type, String description, boolean required) {}

    public record ToolSpec(
            String name,
            String description,
            Map<String, ToolParam> inputSchema,
            java.util.function.Function<InvocationContext, Mono<Map<String, Object>>> handler
    ) {}

    private record DefaultInvocationContext(Map<String, String> args) implements InvocationContext {
        @Override
        public String arg(String name) {
            return args == null ? null : args.get(name);
        }
    }
}
