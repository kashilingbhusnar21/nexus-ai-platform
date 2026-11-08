package com.nexusai.platform.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

public record ExtractRequest(
        @NotBlank(message = "text is required")
        @Size(max = 50000, message = "text must not exceed 50,000 characters")
        String text,

        @Size(max = 200, message = "entityType must not exceed 200 characters")
        String entityType
) {}
