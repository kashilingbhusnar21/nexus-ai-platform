package com.nexusai.platform.dto;

import org.springframework.lang.Nullable;

public record StreamingChunkResponse(
        String conversationId,
        Long sequence,
        String delta,
        boolean done,

        @Nullable
        String finishReason
) {
}
