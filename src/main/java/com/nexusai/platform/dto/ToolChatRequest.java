package com.nexusai.platform.dto;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

public record ToolChatRequest(
        @NotBlank(message = "message is required")
        @Size(max = 20000, message = "message must not exceed 20,000 characters")
        String message,

        @Size(max = 10000, message = "systemPrompt must not exceed 10,000 characters")
        String systemPrompt,

        @Size(max = 80, message = "conversationId must not exceed 80 characters")
        String conversationId,

        @Min(value = 1, message = "maxToolCalls must be at least 1")
        @Max(value = 20, message = "maxToolCalls must not exceed 20")
        Integer maxToolCalls
) {}
