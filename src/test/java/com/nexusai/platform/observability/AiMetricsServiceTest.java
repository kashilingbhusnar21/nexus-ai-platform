package com.nexusai.platform.observability;

import io.micrometer.core.instrument.simple.SimpleMeterRegistry;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.time.Duration;

import static org.junit.jupiter.api.Assertions.assertEquals;

class AiMetricsServiceTest {

    private SimpleMeterRegistry registry;
    private AiMetricsService service;

    @BeforeEach
    void setUp() {
        registry = new SimpleMeterRegistry();
        service = new AiMetricsService(registry);
    }

    @Test
    @DisplayName("increment registers and accumulates a counter for the given tags")
    void incrementAccumulatesCounter() {
        service.increment("ai.chat.requests", "model", "gemini");
        service.increment("ai.chat.requests", "model", "gemini");

        assertEquals(2.0d, registry.get("ai.chat.requests").tag("model", "gemini").counter().count());
    }

    @Test
    @DisplayName("timed executes the block, returns its value, and records one timer sample")
    void timedRecordsDurationAndReturnsValue() {
        String result = service.timed("ai.chat.latency", () -> "ok", "op", "chat");

        assertEquals("ok", result);
        assertEquals(1L, registry.get("ai.chat.latency").tag("op", "chat").timer().count());
    }

    @Test
    @DisplayName("recordDuration records a timer sample for the given tags")
    void recordDurationRecordsTimer() {
        service.recordDuration("ai.rag.latency", Duration.ofMillis(5), "op", "rag");

        assertEquals(1L, registry.get("ai.rag.latency").tag("op", "rag").timer().count());
    }
}
