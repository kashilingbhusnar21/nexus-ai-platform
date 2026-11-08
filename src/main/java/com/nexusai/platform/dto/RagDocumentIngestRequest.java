package com.nexusai.platform.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

public record RagDocumentIngestRequest(
        @NotBlank(message = "content is required")
        @Size(max = 200_000, message = "content must not exceed 200,000 characters")
        String content,

        @NotBlank(message = "fileName is required")
        @Size(max = 255, message = "fileName must not exceed 255 characters")
        String fileName,

        @NotBlank(message = "contentType is required")
        @Size(max = 100, message = "contentType must not exceed 100 characters")
        String contentType,

        @Size(max = 500, message = "source must not exceed 500 characters")
        String source,

        @Size(max = 100, message = "category must not exceed 100 characters")
        String category,

        @Size(max = 100, message = "tenantId must not exceed 100 characters")
        String tenantId
) {
}
