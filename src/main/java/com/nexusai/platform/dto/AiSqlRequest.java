package com.nexusai.platform.dto;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

import java.util.List;

public record AiSqlRequest(
        @NotBlank(message = "question is required")
        @Size(max = 5000, message = "question must not exceed 5,000 characters")
        String question,

        @Size(max = 100, message = "dialect must not exceed 100 characters")
        String dialect,

        List<String> tablesAllowList,

        @Min(value = 1, message = "maxRows must be at least 1")
        @Max(value = 1000, message = "maxRows must not exceed 1,000")
        Integer maxRows,

        Boolean execute,

        @Size(max = 80, message = "model must not exceed 80 characters")
        String model
) {
}
