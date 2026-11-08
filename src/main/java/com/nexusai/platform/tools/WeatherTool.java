package com.nexusai.platform.tools;

import com.nexusai.platform.exception.ErrorCode;
import com.nexusai.platform.exception.SwValidationException;
import lombok.RequiredArgsConstructor;
import org.springframework.ai.tool.annotation.Tool;
import org.springframework.ai.tool.annotation.ToolParam;
import org.springframework.stereotype.Component;
import org.springframework.util.StringUtils;

import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ThreadLocalRandom;

@Component
@RequiredArgsConstructor
public class WeatherTool {

    private final ToolExecutionTracker tracker;

    private static final List<String> CONDITIONS =
            List.of("Sunny", "Partly Cloudy", "Cloudy", "Light Rain", "Thunderstorm", "Foggy", "Windy", "Snow");

    private static final Map<String, Double> CITY_BASE_TEMP_C = Map.ofEntries(
            Map.entry("dubai", 34.0),
            Map.entry("london", 15.0),
            Map.entry("new york", 22.0),
            Map.entry("newyork", 22.0),
            Map.entry("tokyo", 26.0),
            Map.entry("paris", 18.0),
            Map.entry("sydney", 20.0),
            Map.entry("berlin", 16.0),
            Map.entry("singapore", 30.0),
            Map.entry("mumbai", 32.0),
            Map.entry("riyadh", 38.0),
            Map.entry("cairo", 33.0),
            Map.entry("los angeles", 24.0),
            Map.entry("losangeles", 24.0),
            Map.entry("hong kong", 29.0),
            Map.entry("hongkong", 29.0)
    );

    @Tool(name = "weather_current", description =
            "Return the current weather for a given city including temperature in Celsius and Fahrenheit, humidity, " +
            "wind speed, and a human-readable condition summary. Use whenever a user asks about the weather in a place.")
    public WeatherReport getCurrentWeather(
            @ToolParam(description = "City name (optionally with country), case insensitive; e.g. 'London', 'Dubai, UAE'", required = true) String city) {
        long start = System.nanoTime();
        if (!StringUtils.hasText(city) || city.trim().isBlank()) {
            SwValidationException ex = new SwValidationException(
                    "City parameter is required and must not be empty");
            tracker.record("weather_current", "{\"city\":\"\"}",
                    "{\"error\":\"EMPTY_CITY\"}",
                    (System.nanoTime() - start) / 1_000_000L);
            throw ex;
        }
        if (city.length() > 200) {
            SwValidationException ex = new SwValidationException("City name must be 200 characters or fewer");
            tracker.record("weather_current", "{\"city\":\"<truncated>\"}",
                    "{\"error\":\"CITY_TOO_LONG\"}",
                    (System.nanoTime() - start) / 1_000_000L);
            throw ex;
        }

        String normCity = city.strip().toLowerCase(java.util.Locale.ROOT);
        Double baseTempC = CITY_BASE_TEMP_C.entrySet().stream()
                .filter(e -> normCity.contains(e.getKey()))
                .map(Map.Entry::getValue)
                .findFirst()
                .orElse(22.0);

        ThreadLocalRandom rnd = ThreadLocalRandom.current();
        double tempC = round1(baseTempC + rnd.nextDouble(-3.0, 3.0));
        double tempF = round1(tempC * 9.0 / 5.0 + 32.0);
        int humidity = rnd.nextInt(25, 95);
        double windKmh = round1(rnd.nextDouble(0.0, 45.0));
        String condition = CONDITIONS.get(rnd.nextInt(CONDITIONS.size()));

        WeatherReport report = new WeatherReport(city.strip(), tempC, tempF, humidity, windKmh, condition, Instant.now().toString());
        tracker.record("weather_current",
                "{\"city\":\"" + jsonEscape(city.strip()) + "\"}",
                toJson(report),
                (System.nanoTime() - start) / 1_000_000L);
        return report;
    }

    private static String toJson(WeatherReport r) {
        return "{\"city\":\"" + jsonEscape(r.city()) + "\"," +
                "\"tempC\":" + r.tempC() + "," +
                "\"tempF\":" + r.tempF() + "," +
                "\"humidity\":" + r.humidity() + "," +
                "\"windKmh\":" + r.windKmh() + "," +
                "\"condition\":\"" + jsonEscape(r.condition()) + "\"," +
                "\"observedAt\":\"" + jsonEscape(r.observedAt()) + "\"}";
    }

    private static String jsonEscape(String s) {
        if (s == null) return "";
        return s.replace("\\", "\\\\").replace("\"", "\\\"");
    }

    private static double round1(double v) {
        return Math.round(v * 10.0) / 10.0;
    }

    public record WeatherReport(
            String city,
            Double tempC,
            Double tempF,
            Integer humidity,
            Double windKmh,
            String condition,
            String observedAt
    ) {}
}
