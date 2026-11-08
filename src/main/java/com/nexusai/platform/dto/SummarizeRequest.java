package com.nexusai.platform.dto;

import com.nexusai.platform.structured.SummarizationMode;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

public record SummarizeRequest(
        @NotBlank(message = "text is required")
        @Size(max = 100000, message = "text must not exceed 100,000 characters")
        String text,

        @NotNull(message = "mode is required")
        SummarizationMode mode,

        @Size(max = 500, message = "customInstructions must not exceed 500 characters")
        String customInstructions,

        @jakarta.validation.constraints.Min(value = 1, message = "maxSentences must be at least 1")
        @jakarta.validation.constraints.Max(value = 100, message = "maxSentences must not exceed 100")
        Integer maxSentences
) {}
