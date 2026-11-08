package com.nexusai.platform.dto;

import com.fasterxml.jackson.annotation.JsonInclude;

@JsonInclude(JsonInclude.Include.NON_NULL)
public record ClassifyResponse(
        String category,
        Priority priority,
        Double confidence,
        String sentiment,
        Long latencyMs,
        String reasoning
) {

    public enum Priority {
        LOW,
        MEDIUM,
        HIGH,
        CRITICAL
    }
}
