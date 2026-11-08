package com.nexusai.platform.dto;

import java.time.Instant;

public record ConversationSummaryResponse(
        String id,
        String title,
        Integer messageCount,
        Instant createdAt,
        Instant updatedAt
) {
}
