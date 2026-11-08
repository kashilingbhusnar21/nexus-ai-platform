package com.nexusai.platform.exception;

public enum ErrorCode {

    INVALID_REQUEST(400),
    VALIDATION_ERROR(400),
    AUTHENTICATION_FAILURE(401),
    AUTHORIZATION_FAILURE(403),
    LLM_FAILURE(500),
    PROVIDER_ERROR(502),
    TIMEOUT(504),
    RATE_LIMITED(429),
    VECTOR_STORE_FAILURE(500),
    MCP_FAILURE(500),
    TOOL_FAILURE(500),
    RESOURCE_NOT_FOUND(404),
    CONFLICT(409),
    EXTERNAL_SERVICE_FAILURE(502),
    INTERNAL_ERROR(500);

    private final int defaultHttpStatus;

    ErrorCode(int defaultHttpStatus) {
        this.defaultHttpStatus = defaultHttpStatus;
    }

    public int getDefaultHttpStatus() {
        return defaultHttpStatus;
    }
}
