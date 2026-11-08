package com.nexusai.platform.dto;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

public record RagQueryRequest(
        @NotBlank(message = "question is required")
        @Size(max = 10_000, message = "question must not exceed 10,000 characters")
        String question,

        @Min(value = 1, message = "topK must be at least 1")
        @Max(value = 20, message = "topK must not exceed 20")
        Integer topK,

        @Size(max = 80, message = "conversationId must not exceed 80 characters")
        String conversationId,

        @Size(max = 100, message = "category must not exceed 100 characters")
        String category,

        @Size(max = 100, message = "tenantId must not exceed 100 characters")
        String tenantId
) {
}
