package com.nexusai.platform.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

import java.util.List;

public record ImageAnalyzeRequest(
        @NotBlank(message = "question is required")
        @Size(max = 5000, message = "question must not exceed 5,000 characters")
        String question,

        @Size(max = 255, message = "imageUrl must not exceed 255 characters")
        String imageUrl,

        @Size(max = 8_000_000, message = "imageBase64 payload is too large (max 8MB encoded)")
        String imageBase64,

        @Size(max = 120, message = "contentType must not exceed 120 characters")
        String contentType,

        @Size(max = 80, message = "model must not exceed 80 characters")
        String model,

        List<String> detailTags
) {
}
