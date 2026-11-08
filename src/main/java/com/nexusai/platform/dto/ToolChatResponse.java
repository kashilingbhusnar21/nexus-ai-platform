package com.nexusai.platform.dto;

import com.fasterxml.jackson.annotation.JsonInclude;

import java.util.List;

@JsonInclude(JsonInclude.Include.NON_NULL)
public record ToolChatResponse(
        String answer,
        String conversationId,
        String model,
        Long latencyMs,
        Integer toolCallCount,
        List<ToolCallRecord> toolCalls,
        TokenUsage tokenUsage
) {

    @JsonInclude(JsonInclude.Include.NON_NULL)
    public record ToolCallRecord(
            Integer sequence,
            String toolName,
            String argumentsJson,
            String resultJson,
            Long durationMs,
            String error
    ) {}

    @JsonInclude(JsonInclude.Include.NON_NULL)
    public record TokenUsage(
            Long promptTokens,
            Long completionTokens,
            Long totalTokens
    ) {}
}
