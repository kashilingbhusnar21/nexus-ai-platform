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
public class CustomerServiceTool {

    private final ToolExecutionTracker tracker;

    private static final List<Customer> DATASET;

    static {
        List<Customer> seed = new ArrayList<>();
        seed.add(new Customer(1001L, "Acme Corporation", "billing@acme.example", "Platinum", 1_250_430.55, "New York, USA"));
        seed.add(new Customer(1002L, "Globex Industries", "contact@globex.example", "Gold", 840_210.00, "London, UK"));
        seed.add(new Customer(1003L, "Initech LLC", "support@initech.example", "Silver", 120_550.75, "Austin, USA"));
        seed.add(new Customer(1004L, "Umbrella Co.", "info@umbrella.example", "Bronze", 45_330.20, "Berlin, DE"));
        seed.add(new Customer(1005L, "Stark Industries", "hello@stark.example", "Platinum", 3_505_100.99, "Los Angeles, USA"));
        seed.add(new Customer(1006L, "Wayne Enterprises", "ops@wayne.example", "Platinum", 2_888_000.00, "Gotham, USA"));
        seed.add(new Customer(1007L, "Hooli", "accounts@hooli.example", "Gold", 620_440.30, "Silicon Valley, USA"));
        seed.add(new Customer(1008L, "Pied Piper", "biz@piedpiper.example", "Silver", 95_120.10, "Silicon Valley, USA"));
        seed.add(new Customer(1009L, "Soylent Corp", "green@soylent.example", "Bronze", 30_900.00, "Chicago, USA"));
        seed.add(new Customer(1010L, "Tyrell Corporation", "replicant@tyrell.example", "Gold", 780_600.50, "Los Angeles, USA"));
        DATASET = Collections.unmodifiableList(seed);
    }

    @Tool(name = "customer_get_by_id", description =
            "Look up a single customer by their numeric customer ID and return their full record including name, email, tier, revenue, and location. " +
            "This is an allowlisted read-only operation.")
    public Customer getCustomerById(
            @ToolParam(description = "The unique numeric customer identifier, e.g. 1001", required = true) Long customerId) {
        long start = System.nanoTime();
        if (customerId == null) {
            SwValidationException ex = new SwValidationException("customerId is required");
            tracker.record("customer_get_by_id", "{}", "{\"error\":\"NULL_ID\"}",
                    (System.nanoTime() - start) / 1_000_000L);
            throw ex;
        }
        if (customerId <= 0) {
            SwValidationException ex = new SwValidationException("customerId must be a positive long integer");
            tracker.record("customer_get_by_id", "{\"customerId\":" + customerId + "}",
                    "{\"error\":\"INVALID_ID_RANGE\"}",
                    (System.nanoTime() - start) / 1_000_000L);
            throw ex;
        }
        Customer result = null;
        for (Customer c : DATASET) {
            if (Objects.equals(c.id(), customerId)) {
                result = c;
                break;
            }
        }
        if (result == null) {
            tracker.record("customer_get_by_id", "{\"customerId\":" + customerId + "}",
                    "null",
                    (System.nanoTime() - start) / 1_000_000L);
            return null;
        }
        tracker.record("customer_get_by_id",
                "{\"customerId\":" + customerId + "}",
                customerJson(result),
                (System.nanoTime() - start) / 1_000_000L);
        return result;
    }

    @Tool(name = "customer_search", description =
            "Allowlisted customer search. Return a list of customers (max 10 matches) whose name, email, tier, or location CONTAINS the keyword (case-insensitive). " +
            "Results are sorted by annual revenue descending. Use to find customers by name, email, tier, or location.")
    public List<Customer> searchCustomers(
            @ToolParam(description = "Free-text keyword to search across name, email, tier, location", required = true) String keyword) {
        long start = System.nanoTime();
        if (!StringUtils.hasText(keyword)) {
            SwValidationException ex = new SwValidationException(
                    "keyword is required; empty search is not allowed to prevent full-table exposure");
            tracker.record("customer_search", "{\"keyword\":\"\"}",
                    "{\"error\":\"EMPTY_KEYWORD\"}",
                    (System.nanoTime() - start) / 1_000_000L);
            throw ex;
        }
        if (keyword.length() > 80) {
            SwValidationException ex = new SwValidationException("keyword must be 80 characters or fewer");
            tracker.record("customer_search", "{\"keyword\":\"<truncated>\"}",
                    "{\"error\":\"KEYWORD_TOO_LONG\"}",
                    (System.nanoTime() - start) / 1_000_000L);
            throw ex;
        }
        String needle = keyword.strip().toLowerCase(Locale.ROOT);
        List<Customer> matches = new ArrayList<>();
        for (Customer c : DATASET) {
            if (containsIgnoreCase(c.name, needle)
                    || containsIgnoreCase(c.email, needle)
                    || containsIgnoreCase(c.tier, needle)
                    || containsIgnoreCase(c.location, needle)) {
                matches.add(c);
            }
        }
        matches.sort(Comparator.comparing(Customer::annualRevenue).reversed());
        List<Customer> truncated = matches.size() > 10 ? matches.subList(0, 10) : matches;
        tracker.record("customer_search",
                "{\"keyword\":\"" + jsonEscape(keyword.strip()) + "\"}",
                "{\"count\":" + truncated.size() + "}",
                (System.nanoTime() - start) / 1_000_000L);
        return truncated;
    }

    private static boolean containsIgnoreCase(String hay, String needle) {
        return hay != null && hay.toLowerCase(Locale.ROOT).contains(needle);
    }

    private static String customerJson(Customer c) {
        return "{\"id\":" + c.id() + "," +
                "\"name\":\"" + jsonEscape(c.name()) + "\"," +
                "\"email\":\"" + jsonEscape(c.email()) + "\"," +
                "\"tier\":\"" + jsonEscape(c.tier()) + "\"," +
                "\"annualRevenue\":" + c.annualRevenue() + "," +
                "\"location\":\"" + jsonEscape(c.location()) + "\"}";
    }

    private static String jsonEscape(String s) {
        if (s == null) return "";
        return s.replace("\\", "\\\\").replace("\"", "\\\"");
    }

    public record Customer(
            Long id,
            String name,
            String email,
            String tier,
            Double annualRevenue,
            String location
    ) {}
}
