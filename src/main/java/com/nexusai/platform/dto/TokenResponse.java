package com.nexusai.platform.dto;

import java.util.List;

public record TokenResponse(
        String accessToken,
        String tokenType,
        long expiresInSeconds,
        String subject,
        List<String> roles
) {
}
