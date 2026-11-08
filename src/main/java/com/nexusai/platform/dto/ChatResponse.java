package com.nexusai.platform.dto;

import com.fasterxml.jackson.annotation.JsonInclude;

import java.util.List;

@JsonInclude(JsonInclude.Include.NON_NULL)
public record ChatResponse(
        String answer,
        String conversationId,
        String model,
        Long latencyMs,
        TokenUsage usage,
        List<ChatMessageSlim> history
) {
    public ChatResponse(String answer) {
        this(answer, null, null, null, null, null);
    }

    public ChatResponse(String answer, String conversationId, String model) {
        this(answer, conversationId, model, null, null, null);
    }

    public ChatResponse(String answer, String conversationId, String model, Long latencyMs, TokenUsage usage, List<ChatMessageSlim> history) {
        this.answer = answer;
        this.conversationId = conversationId;
        this.model = model;
        this.latencyMs = latencyMs;
        this.usage = usage;
        this.history = history;
    }

    public record TokenUsage(Long promptTokens, Long completionTokens, Long totalTokens) {}
    public record ChatMessageSlim(String role, String content) {}
}
