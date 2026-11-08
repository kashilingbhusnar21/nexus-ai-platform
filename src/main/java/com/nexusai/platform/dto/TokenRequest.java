package com.nexusai.platform.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

public record TokenRequest(
        @NotBlank(message = "username is required")
        @Size(max = 200, message = "username must not exceed 200 characters")
        String username,

        @NotBlank(message = "password is required")
        @Size(max = 500, message = "password must not exceed 500 characters")
        String password
) {
}
