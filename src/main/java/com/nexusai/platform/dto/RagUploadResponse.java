package com.nexusai.platform.dto;

import java.time.Instant;

public record RagUploadResponse(
        String documentId,
        String fileName,
        String contentType,
        Long sizeBytes,
        Integer chunkCount,
        String status,
        String message,
        Instant createdAt
) {
}
