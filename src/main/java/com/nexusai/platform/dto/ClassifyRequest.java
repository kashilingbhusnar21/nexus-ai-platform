package com.nexusai.platform.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

import java.util.List;

public record ClassifyRequest(
        @NotBlank(message = "text is required")
        @Size(max = 50000, message = "text must not exceed 50,000 characters")
        String text,

        @Size(max = 50, message = "allowedCategories list must not exceed 50 entries")
        List<@Size(max = 100, message = "category must not exceed 100 characters") String> allowedCategories
) {}
