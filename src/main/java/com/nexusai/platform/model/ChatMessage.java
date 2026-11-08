package com.nexusai.platform.model;

import java.time.Instant;

public record ChatMessage(
        ChatRole role,
        String content,
        Instant timestamp
) {
    public ChatMessage(ChatRole role, String content) {
        this(role, content, Instant.now());
    }
}
