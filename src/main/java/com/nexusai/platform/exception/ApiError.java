package com.nexusai.platform.exception;

import java.time.Instant;

public record ApiError(
        Instant timestamp,
        int status,
        ErrorCode code,
        String message,
        String path
) {

    public ApiError {
        if (timestamp == null) {
            timestamp = Instant.now();
        }
    }
}
