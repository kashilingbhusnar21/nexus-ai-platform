package com.nexusai.platform.dto;

import jakarta.validation.constraints.DecimalMax;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

public record ChatRequest(
        @NotBlank(message = "message is required")
        @Size(max = 10000, message = "message must not exceed 10000 characters")
        String message,

        @Size(max = 10000, message = "systemPrompt must not exceed 10000 characters")
        String systemPrompt,

        String conversationId,

        @Size(max = 100, message = "model must not exceed 100 characters")
        String model,

        @DecimalMax(value = "2.0", message = "temperature must be at most 2.0")
        @DecimalMin(value = "0.0", message = "temperature must be at least 0.0")
        Double temperature,

        @Min(value = 1, message = "maxTokens must be at least 1")
        @Max(value = 32000, message = "maxTokens must be at most 32000")
        Integer maxTokens,

        Boolean stream
) {
    public ChatRequest {
        if (stream == null) {
            stream = Boolean.FALSE;
        }
    }
}
