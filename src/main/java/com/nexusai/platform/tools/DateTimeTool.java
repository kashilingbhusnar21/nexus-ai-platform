package com.nexusai.platform.tools;

import com.nexusai.platform.exception.ErrorCode;
import com.nexusai.platform.exception.SwValidationException;
import lombok.RequiredArgsConstructor;
import org.springframework.ai.tool.annotation.Tool;
import org.springframework.ai.tool.annotation.ToolParam;
import org.springframework.stereotype.Component;
import org.springframework.util.StringUtils;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.time.format.DateTimeParseException;
import java.time.temporal.ChronoUnit;

@Component
@RequiredArgsConstructor
public class DateTimeTool {

    private final ToolExecutionTracker tracker;

    private static final DateTimeFormatter DATE_FMT = DateTimeFormatter.ISO_LOCAL_DATE;

    @Tool(name = "datetime_current_date", description =
            "Return today's date as ISO-8601 (yyyy-MM-dd) in the system default time zone. Use when you need today's date.")
    public String getCurrentDate() {
        long start = System.nanoTime();
        String result = LocalDate.now().format(DATE_FMT);
        tracker.record("datetime_current_date", "{}", "\"" + result + "\"",
                (System.nanoTime() - start) / 1_000_000L);
        return result;
    }

    @Tool(name = "datetime_current_time", description =
            "Return the current wall-clock time as ISO-8601 HH:mm:ss in the system default time zone. Use when you need the current time of day.")
    public String getCurrentTime() {
        long start = System.nanoTime();
        String result = LocalTime.now().truncatedTo(ChronoUnit.SECONDS).format(DateTimeFormatter.ISO_LOCAL_TIME);
        tracker.record("datetime_current_time", "{}", "\"" + result + "\"",
                (System.nanoTime() - start) / 1_000_000L);
        return result;
    }

    @Tool(name = "datetime_current_datetime", description =
            "Return the current full date and time as ISO-8601 (yyyy-MM-dd'T'HH:mm:ss) in the system default time zone. Use when you need both date and time.")
    public String getCurrentDateTime() {
        long start = System.nanoTime();
        String result = LocalDateTime.now().truncatedTo(ChronoUnit.SECONDS).format(DateTimeFormatter.ISO_LOCAL_DATE_TIME);
        tracker.record("datetime_current_datetime", "{}", "\"" + result + "\"",
                (System.nanoTime() - start) / 1_000_000L);
        return result;
    }

    @Tool(name = "datetime_day_of_week", description =
            "Return the day of the week name (e.g. MONDAY, TUESDAY) for a provided ISO-8601 date string (yyyy-MM-dd).")
    public String getDayOfWeek(
            @ToolParam(description = "Date as yyyy-MM-dd, e.g. '2026-12-31'", required = true) String date) {
        long start = System.nanoTime();
        if (!StringUtils.hasText(date)) {
            SwValidationException ex = new SwValidationException(
                    "date parameter is required for day-of-week lookup");
            tracker.record("datetime_day_of_week", "{\"date\":\"\"}",
                    "{\"error\":\"EMPTY_DATE\"}",
                    (System.nanoTime() - start) / 1_000_000L);
            throw ex;
        }
        try {
            LocalDate d = LocalDate.parse(date.strip(), DATE_FMT);
            String dow = d.getDayOfWeek().name();
            tracker.record("datetime_day_of_week",
                    "{\"date\":\"" + date.strip() + "\"}",
                    "\"" + dow + "\"",
                    (System.nanoTime() - start) / 1_000_000L);
            return dow;
        } catch (DateTimeParseException ex) {
            SwValidationException swEx = new SwValidationException(
                    "Invalid date format: expected yyyy-MM-dd but got '" + date + "'");
            tracker.record("datetime_day_of_week",
                    "{\"date\":\"" + date.strip() + "\"}",
                    "{\"error\":\"INVALID_DATE_FORMAT\"}",
                    (System.nanoTime() - start) / 1_000_000L);
            throw swEx;
        }
    }

    @Tool(name = "datetime_days_between", description =
            "Compute the number of whole days between two ISO-8601 dates (yyyy-MM-dd). Returns a signed integer; positive if date2 is after date1.")
    public Long daysBetween(
            @ToolParam(description = "Start date yyyy-MM-dd (inclusive)", required = true) String date1,
            @ToolParam(description = "End date yyyy-MM-dd (inclusive)", required = true) String date2) {
        long start = System.nanoTime();
        if (!StringUtils.hasText(date1) || !StringUtils.hasText(date2)) {
            SwValidationException ex = new SwValidationException("Both date1 and date2 are required");
            tracker.record("datetime_days_between",
                    "{\"date1\":\"" + safe(date1) + "\",\"date2\":\"" + safe(date2) + "\"}",
                    "{\"error\":\"MISSING_DATE\"}",
                    (System.nanoTime() - start) / 1_000_000L);
            throw ex;
        }
        try {
            LocalDate d1 = LocalDate.parse(date1.strip(), DATE_FMT);
            LocalDate d2 = LocalDate.parse(date2.strip(), DATE_FMT);
            Long result = ChronoUnit.DAYS.between(d1, d2);
            tracker.record("datetime_days_between",
                    "{\"date1\":\"" + date1.strip() + "\",\"date2\":\"" + date2.strip() + "\"}",
                    String.valueOf(result),
                    (System.nanoTime() - start) / 1_000_000L);
            return result;
        } catch (DateTimeParseException ex) {
            SwValidationException swEx = new SwValidationException(
                    "Invalid date format in date1 or date2: expected yyyy-MM-dd");
            tracker.record("datetime_days_between",
                    "{\"date1\":\"" + safe(date1) + "\",\"date2\":\"" + safe(date2) + "\"}",
                    "{\"error\":\"INVALID_DATE_FORMAT\"}",
                    (System.nanoTime() - start) / 1_000_000L);
            throw swEx;
        }
    }

    @Tool(name = "datetime_zone_offset", description =
            "Return the offset in hours from UTC for a given time-zone ID (e.g. 'Asia/Dubai' returns 4.0). Use when computing time across zones.")
    public Double getZoneOffsetHours(
            @ToolParam(description = "IANA time zone ID, e.g. 'Europe/London', 'America/New_York'", required = true) String zoneId) {
        long start = System.nanoTime();
        if (!StringUtils.hasText(zoneId)) {
            SwValidationException ex = new SwValidationException("zoneId is required");
            tracker.record("datetime_zone_offset", "{\"zoneId\":\"\"}",
                    "{\"error\":\"EMPTY_ZONE\"}",
                    (System.nanoTime() - start) / 1_000_000L);
            throw ex;
        }
        try {
            ZoneId z = ZoneId.of(zoneId.strip());
            long offsetSeconds = z.getRules().getOffset(java.time.Instant.now()).getTotalSeconds();
            double offsetHours = offsetSeconds / 3600.0;
            double rounded = Math.round(offsetHours * 100.0) / 100.0;
            tracker.record("datetime_zone_offset",
                    "{\"zoneId\":\"" + jsonEscape(zoneId.strip()) + "\"}",
                    String.valueOf(rounded),
                    (System.nanoTime() - start) / 1_000_000L);
            return rounded;
        } catch (Exception ex) {
            SwValidationException swEx = new SwValidationException(
                    "Unknown time zone ID: '" + zoneId + "'");
            tracker.record("datetime_zone_offset",
                    "{\"zoneId\":\"" + safe(zoneId) + "\"}",
                    "{\"error\":\"UNKNOWN_ZONE\"}",
                    (System.nanoTime() - start) / 1_000_000L);
            throw swEx;
        }
    }

    private static String safe(String s) {
        return s == null ? "" : s.strip();
    }

    private static String jsonEscape(String s) {
        if (s == null) return "";
        return s.replace("\\", "\\\\").replace("\"", "\\\"");
    }
}
