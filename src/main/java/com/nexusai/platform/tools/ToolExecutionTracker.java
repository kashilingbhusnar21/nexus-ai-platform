package com.nexusai.platform.tools;

import org.springframework.stereotype.Component;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.concurrent.atomic.AtomicInteger;

@Component
public class ToolExecutionTracker {

    private final ThreadLocal<List<ToolCallRecord>> records = ThreadLocal.withInitial(ArrayList::new);
    private final ThreadLocal<AtomicInteger> sequence = ThreadLocal.withInitial(() -> new AtomicInteger(1));

    public void record(String toolName, String argumentsJson, String resultJson, long durationMs) {
        List<ToolCallRecord> list = records.get();
        if (list == null) {
            list = new ArrayList<>();
            records.set(list);
        }
        int seq = sequence.get().incrementAndGet();
        list.add(new ToolCallRecord(toolName, argumentsJson, resultJson, durationMs, seq - 1));
    }

    public List<ToolCallRecord> drainAndClear() {
        List<ToolCallRecord> current = records.get();
        if (current == null || current.isEmpty()) {
            return Collections.emptyList();
        }
        List<ToolCallRecord> snapshot = List.copyOf(current);
        current.clear();
        sequence.set(new AtomicInteger(1));
        return snapshot;
    }

    public record ToolCallRecord(
            String toolName,
            String argumentsJson,
            String resultJson,
            Long durationMs,
            Integer sequence
    ) {}
}
