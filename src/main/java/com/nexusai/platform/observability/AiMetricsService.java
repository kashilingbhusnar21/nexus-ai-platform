package com.nexusai.platform.observability;

import io.micrometer.core.instrument.Counter;
import io.micrometer.core.instrument.MeterRegistry;
import io.micrometer.core.instrument.Timer;
import org.springframework.stereotype.Component;

import java.time.Duration;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Supplier;

@Component
public class AiMetricsService {

    private final MeterRegistry registry;
    private final Map<String, Counter> counterCache = new ConcurrentHashMap<>();
    private final Map<String, Timer> timerCache = new ConcurrentHashMap<>();

    public AiMetricsService(MeterRegistry registry) {
        this.registry = registry;
    }

    public void increment(String name, String... tags) {
        counter(name, tags).increment();
    }

    public <T> T timed(String name, Supplier<T> block, String... tags) {
        Timer.Sample sample = Timer.start(registry);
        try {
            return block.get();
        } finally {
            sample.stop(timer(name, tags));
        }
    }

    public void recordDuration(String name, Duration duration, String... tags) {
        timer(name, tags).record(duration);
    }

    private Counter counter(String name, String... tags) {
        return counterCache.computeIfAbsent(name + tagKey(tags), k -> Counter.builder(name)
                .tags(tags)
                .register(registry));
    }

    private Timer timer(String name, String... tags) {
        return timerCache.computeIfAbsent(name + tagKey(tags), k -> Timer.builder(name)
                .publishPercentileHistogram()
                .tags(tags)
                .register(registry));
    }

    private static String tagKey(String... tags) {
        if (tags == null || tags.length == 0) return "";
        return "|tags=" + String.join(",", tags);
    }
}
