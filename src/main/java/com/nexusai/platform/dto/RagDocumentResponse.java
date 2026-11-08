package com.nexusai.platform.dto;

import java.time.Instant;

public record RagDocumentResponse(
        String documentId,
        String fileName,
        String contentType,
        String source,
        String category,
        String tenantId,
        Integer chunkCount,
        Long sizeBytes,
        Integer pageCount,
        String checksum,
        String status,
        Instant createdAt
) {
    public RagDocumentResponse(String documentId, String fileName, String contentType, String source,
                               String category, String tenantId, Integer chunkCount, Instant createdAt) {
        this(documentId, fileName, contentType, source, category, tenantId, chunkCount,
                null, null, null, null, createdAt);
    }
}
