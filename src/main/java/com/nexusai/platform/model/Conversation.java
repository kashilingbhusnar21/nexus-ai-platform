package com.nexusai.platform.model;

import com.fasterxml.jackson.annotation.JsonInclude;

import java.time.Instant;

@JsonInclude(JsonInclude.Include.NON_NULL)
public record Conversation(
        String id,
        String title,
        String userId,
        Instant createdAt,
        Instant updatedAt,
        Integer messageCount
) {
    public Conversation {
        if (title == null) {
            title = "Untitled";
        }
        if (messageCount == null) {
            messageCount = 0;
        }
        if (createdAt == null) {
            createdAt = Instant.now();
        }
        if (updatedAt == null) {
            updatedAt = createdAt;
        }
    }
}
