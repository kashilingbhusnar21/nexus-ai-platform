package com.nexusai.platform.tools;

import com.nexusai.platform.exception.ErrorCode;
import com.nexusai.platform.exception.SwValidationException;
import lombok.RequiredArgsConstructor;
import org.springframework.ai.tool.annotation.Tool;
import org.springframework.ai.tool.annotation.ToolParam;
import org.springframework.stereotype.Component;
import org.springframework.util.StringUtils;

import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.Objects;

@Component
@RequiredArgsConstructor
public class ProductSearchTool {

    private final ToolExecutionTracker tracker;

    private static final List<Product> DATASET;

    static {
        List<Product> seed = new ArrayList<>();
        seed.add(new Product(5001L, "Enterprise Widget A", "Widgets", 299.99, 240, true));
        seed.add(new Product(5002L, "Standard Gadget X", "Gadgets", 49.50, 1800, true));
        seed.add(new Product(5003L, "Premium Thingamajig", "Thingamajigs", 1299.00, 36, true));
        seed.add(new Product(5004L, "Basic Doohickey", "Doohickeys", 9.99, 9500, true));
        seed.add(new Product(5005L, "Industrial Gizmo Pro", "Gizmos", 749.00, 110, true));
        seed.add(new Product(5006L, "Gizmo Lite", "Gizmos", 199.00, 780, false));
        seed.add(new Product(5007L, "Whatsit XL", "Whatsits", 349.50, 420, true));
        seed.add(new Product(5008L, "Contraption Bundle", "Contraptions", 599.00, 70, true));
        seed.add(new Product(5009L, "Economy Widget B", "Widgets", 99.99, 3100, true));
        seed.add(new Product(5010L, "Gadget Z Ultimate", "Gadgets", 199.00, 0, false));
        DATASET = Collections.unmodifiableList(seed);
    }

    @Tool(name = "product_get_by_id", description =
            "Allowlisted read-only lookup of a single product by numeric product ID. Returns the full product record " +
            "including name, category, price, stock quantity, and active-status flag.")
    public Product getProductById(
            @ToolParam(description = "Unique numeric product identifier, e.g. 5001", required = true) Long productId) {
        long start = System.nanoTime();
        if (productId == null) {
            SwValidationException ex = new SwValidationException("productId is required");
            tracker.record("product_get_by_id", "{}", "{\"error\":\"NULL_ID\"}",
                    (System.nanoTime() - start) / 1_000_000L);
            throw ex;
        }
        if (productId <= 0) {
            SwValidationException ex = new SwValidationException("productId must be a positive long integer");
            tracker.record("product_get_by_id", "{\"productId\":" + productId + "}",
                    "{\"error\":\"INVALID_ID_RANGE\"}",
                    (System.nanoTime() - start) / 1_000_000L);
            throw ex;
        }
        Product result = null;
        for (Product p : DATASET) {
            if (Objects.equals(p.id(), productId)) {
                result = p;
                break;
            }
        }
        if (result == null) {
            tracker.record("product_get_by_id", "{\"productId\":" + productId + "}",
                    "null",
                    (System.nanoTime() - start) / 1_000_000L);
            return null;
        }
        tracker.record("product_get_by_id",
                "{\"productId\":" + productId + "}",
                productJson(result),
                (System.nanoTime() - start) / 1_000_000L);
        return result;
    }

    @Tool(name = "product_search", description =
            "Allowlisted read-only product search. Return products (max 20 matches) whose name or category CONTAINS the keyword " +
            "(case-insensitive) and whose price is within the optional [minPrice, maxPrice] window. Results are sorted by price ascending. " +
            "Use when a user asks to search, browse, or filter products by keyword and/or price.")
    public List<Product> searchProducts(
            @ToolParam(description = "Free-text keyword matched against product name and category (case-insensitive). Empty string matches all products.", required = true) String keyword,
            @ToolParam(description = "Optional minimum inclusive price in USD; null or negative value means no lower bound") Double minPrice,
            @ToolParam(description = "Optional maximum inclusive price in USD; null or negative value means no upper bound") Double maxPrice) {
        long start = System.nanoTime();
        String needle = (keyword == null ? "" : keyword).strip().toLowerCase(Locale.ROOT);
        if (minPrice != null && minPrice < 0) minPrice = null;
        if (maxPrice != null && maxPrice < 0) maxPrice = null;

        if (minPrice != null && maxPrice != null && minPrice > maxPrice) {
            SwValidationException ex = new SwValidationException("minPrice must be less than or equal to maxPrice");
            tracker.record("product_search",
                    "{\"keyword\":\"" + jsonEscape(keyword == null ? "" : keyword.strip()) + "\"}",
                    "{\"error\":\"PRICE_WINDOW_INVALID\"}",
                    (System.nanoTime() - start) / 1_000_000L);
            throw ex;
        }

        List<Product> matches = new ArrayList<>();
        for (Product p : DATASET) {
            boolean nameMatch = needle.isEmpty()
                    || containsIgnoreCase(p.name(), needle)
                    || containsIgnoreCase(p.category(), needle);
            if (!nameMatch) continue;
            if (minPrice != null && p.price() < minPrice) continue;
            if (maxPrice != null && p.price() > maxPrice) continue;
            matches.add(p);
        }
        matches.sort(Comparator.comparing(Product::price));
        List<Product> truncated = matches.size() > 20 ? matches.subList(0, 20) : matches;
        tracker.record("product_search",
                "{\"keyword\":\"" + jsonEscape(needle) + "\"," +
                        "\"minPrice\":" + (minPrice == null ? "null" : minPrice) + "," +
                        "\"maxPrice\":" + (maxPrice == null ? "null" : maxPrice) + "}",
                "{\"count\":" + truncated.size() + "}",
                (System.nanoTime() - start) / 1_000_000L);
        return truncated;
    }

    private static boolean containsIgnoreCase(String hay, String needle) {
        return hay != null && hay.toLowerCase(Locale.ROOT).contains(needle);
    }

    private static String productJson(Product p) {
        return "{\"id\":" + p.id() + "," +
                "\"name\":\"" + jsonEscape(p.name()) + "\"," +
                "\"category\":\"" + jsonEscape(p.category()) + "\"," +
                "\"price\":" + p.price() + "," +
                "\"stockQty\":" + p.stockQty() + "," +
                "\"active\":" + p.active() + "}";
    }

    private static String jsonEscape(String s) {
        if (s == null) return "";
        return s.replace("\\", "\\\\").replace("\"", "\\\"");
    }

    public record Product(
            Long id,
            String name,
            String category,
            Double price,
            Integer stockQty,
            Boolean active
    ) {}
}
