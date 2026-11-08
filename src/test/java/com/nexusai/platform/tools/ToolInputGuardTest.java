package com.nexusai.platform.tools;

import com.nexusai.platform.exception.SwValidationException;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

class ToolInputGuardTest {

    private CalculatorTool calc;
    private WeatherTool weather;
    private DateTimeTool dt;
    private CustomerServiceTool cust;
    private ProductSearchTool prod;
    private ToolExecutionTracker tracker;

    @BeforeEach
    void setup() {
        tracker = new ToolExecutionTracker();
        calc = new CalculatorTool(tracker);
        weather = new WeatherTool(tracker);
        dt = new DateTimeTool(tracker);
        cust = new CustomerServiceTool(tracker);
        prod = new ProductSearchTool(tracker);
    }

    @Test
    @DisplayName("Calculator: divide by zero throws SwValidationException")
    void calcDivideByZeroThrows() {
        assertThrows(SwValidationException.class, () -> calc.divide(42.0, 0.0));
    }

    @Test
    @DisplayName("Calculator: sqrt of negative throws SwValidationException")
    void calcSqrtOfNegativeThrows() {
        assertThrows(SwValidationException.class, () -> calc.sqrt(-16.0));
    }

    @Test
    @DisplayName("Calculator: sqrt positive returns correct result and tracks execution")
    void calcSqrtPositiveTracks() {
        Double r = calc.sqrt(16.0);
        assertEquals(4.0, r, 0.0001);
        List<ToolExecutionTracker.ToolCallRecord> all = tracker.drainAndClear();
        assertFalse(all.isEmpty());
        assertEquals("calculator_sqrt", all.get(0).toolName());
        assertNotNull(all.get(0).durationMs());
    }

    @Test
    @DisplayName("Calculator: add/subtract/multiply return correct values")
    void calcBasicArithmetic() {
        assertEquals(11.0, calc.add(5.0, 6.0), 0.0001);
        assertEquals(-1.0, calc.subtract(5.0, 6.0), 0.0001);
        assertEquals(30.0, calc.multiply(5.0, 6.0), 0.0001);
        assertEquals(2.0, calc.divide(10.0, 5.0), 0.0001);
        assertEquals(32.0, calc.power(2.0, 5.0), 0.0001);
    }

    @Test
    @DisplayName("Weather: empty city throws SwValidationException")
    void weatherEmptyCityThrows() {
        assertThrows(SwValidationException.class, () -> weather.getCurrentWeather(""));
    }

    @Test
    @DisplayName("Weather: 201 char city name throws VALIDATION_ERROR")
    void weatherLongCityThrows() {
        assertThrows(SwValidationException.class, () -> weather.getCurrentWeather("a".repeat(201)));
    }

    @Test
    @DisplayName("Weather: known city 'Dubai' returns temp + condition within plausible range")
    void weatherKnownCityPlausible() {
        WeatherTool.WeatherReport w = weather.getCurrentWeather("Dubai, UAE");
        assertNotNull(w);
        assertEquals("Dubai, UAE", w.city());
        assertTrue(w.tempC() > 10.0 && w.tempC() < 50.0,
                "Dubai tempC out of plausible range: " + w.tempC());
        assertNotNull(w.condition());
        assertNotNull(w.observedAt());
    }

    @Test
    @DisplayName("DateTime: dayOfWeek with invalid yyyy-MM-dd throws SwValidationException")
    void dateTimeInvalidDowFormatThrows() {
        assertThrows(SwValidationException.class, () -> dt.getDayOfWeek("not-a-date"));
    }

    @Test
    @DisplayName("DateTime: daysBetween with empty date1 throws")
    void dateTimeDaysBetweenEmptyThrows() {
        assertThrows(SwValidationException.class, () -> dt.daysBetween("", "2026-01-01"));
    }

    @Test
    @DisplayName("DateTime: valid date range returns 365 days for exactly one year 2026")
    void dateTimeDaysBetweenValidYear() {
        assertEquals(365L, dt.daysBetween("2026-01-01", "2027-01-01"));
    }

    @Test
    @DisplayName("DateTime: getCurrentDate/getCurrentTime/getCurrentDateTime return non-empty")
    void dateTimeReturnersReturnNonNull() {
        assertNotNull(dt.getCurrentDate());
        assertNotNull(dt.getCurrentTime());
        assertNotNull(dt.getCurrentDateTime());
    }

    @Test
    @DisplayName("DateTime: invalid zoneId throws UNKNOWN_ZONE")
    void dateTimeInvalidZoneThrows() {
        assertThrows(SwValidationException.class, () -> dt.getZoneOffsetHours("Not/AZone"));
    }

    @Test
    @DisplayName("Customer: null customerId throws")
    void customerNullIdThrows() {
        assertThrows(SwValidationException.class, () -> cust.getCustomerById(null));
    }

    @Test
    @DisplayName("Customer: negative customerId throws INVALID_ID_RANGE")
    void customerNegativeIdThrows() {
        assertThrows(SwValidationException.class, () -> cust.getCustomerById(-5L));
    }

    @Test
    @DisplayName("Customer: getCustomerById(1005) returns Stark Industries with Platinum tier")
    void customerKnownIdLookup() {
        CustomerServiceTool.Customer c = cust.getCustomerById(1005L);
        assertNotNull(c);
        assertEquals("Stark Industries", c.name());
        assertEquals("Platinum", c.tier());
    }

    @Test
    @DisplayName("Customer: getCustomerById(9999) returns null (not found)")
    void customerUnknownIdReturnsNull() {
        assertNull(cust.getCustomerById(9999L));
    }

    @Test
    @DisplayName("Customer: empty search keyword throws to prevent full-table exposure")
    void customerEmptyKeywordBlocksFullScan() {
        assertThrows(SwValidationException.class, () -> cust.searchCustomers(""));
    }

    @Test
    @DisplayName("Customer: keyword=Platinum returns tiered results, max 10, sorted by revenue desc")
    void customerKeywordPlatinumSortRevenueDesc() {
        List<CustomerServiceTool.Customer> results = cust.searchCustomers("Platinum");
        assertFalse(results.isEmpty());
        assertTrue(results.size() <= 10);
        for (CustomerServiceTool.Customer c : results) {
            assertEquals("Platinum", c.tier());
        }
        for (int i = 1; i < results.size(); i++) {
            assertTrue(results.get(i - 1).annualRevenue() >= results.get(i).annualRevenue(),
                    "Results should be sorted by annualRevenue desc");
        }
    }

    @Test
    @DisplayName("Product: minPrice > maxPrice throws PRICE_WINDOW_INVALID")
    void productPriceWindowInvertedThrows() {
        assertThrows(SwValidationException.class, () -> prod.searchProducts("", 500.0, 100.0));
    }

    @Test
    @DisplayName("Product: searchProducts by category Gadgets returns all Gadget entries")
    void productSearchByCategory() {
        List<ProductSearchTool.Product> results = prod.searchProducts("Gadgets", null, null);
        assertFalse(results.isEmpty());
        for (ProductSearchTool.Product p : results) {
            assertEquals("Gadgets", p.category());
        }
    }

    @Test
    @DisplayName("Product: search keyword, price window [0,100] sorted by price ascending")
    void productSearchPriceWindowSortedAsc() {
        List<ProductSearchTool.Product> results = prod.searchProducts("", 0.0, 100.0);
        assertFalse(results.isEmpty());
        for (int i = 1; i < results.size(); i++) {
            assertTrue(results.get(i - 1).price() <= results.get(i).price(),
                    "Results should be sorted ascending by price");
        }
    }

    @Test
    @DisplayName("Product: getProductById with null or negative ID throws validation")
    void productBadIdThrows() {
        assertThrows(SwValidationException.class, () -> prod.getProductById(null));
        assertThrows(SwValidationException.class, () -> prod.getProductById(0L));
    }

    @Test
    @DisplayName("Product: getProductById(5003) returns Premium Thingamajig @ $1299")
    void productKnownId() {
        ProductSearchTool.Product p = prod.getProductById(5003L);
        assertNotNull(p);
        assertTrue(p.name().contains("Thingamajig"));
        assertEquals(1299.0, p.price(), 0.0001);
    }

    @Test
    @DisplayName("ToolExecutionTracker: drainAndClear returns sequenced records and clears thread-local")
    void trackerSequencesAndDrains() {
        tracker.record("A", "{a:1}", "2", 10L);
        tracker.record("B", "{b:2}", "3", 20L);
        List<ToolExecutionTracker.ToolCallRecord> first = tracker.drainAndClear();
        assertEquals(2, first.size());
        assertEquals(1, first.get(0).sequence());
        assertEquals(2, first.get(1).sequence());
        assertTrue(tracker.drainAndClear().isEmpty());
    }
}
