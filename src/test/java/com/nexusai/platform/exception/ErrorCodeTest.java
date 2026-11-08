package com.nexusai.platform.exception;

import org.junit.jupiter.api.Test;

import java.util.Map;
import java.util.stream.Stream;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ErrorCodeTest {

    @Test
    public void errorCodeEntriesExistWithCorrectHttpStatusValues() {
        assertEquals(15, ErrorCode.values().length, "ErrorCode should have exactly 15 entries");

        Map<ErrorCode, Integer> expectedStatuses = Map.ofEntries(
                Map.entry(ErrorCode.INVALID_REQUEST, 400),
                Map.entry(ErrorCode.VALIDATION_ERROR, 400),
                Map.entry(ErrorCode.AUTHENTICATION_FAILURE, 401),
                Map.entry(ErrorCode.AUTHORIZATION_FAILURE, 403),
                Map.entry(ErrorCode.LLM_FAILURE, 500),
                Map.entry(ErrorCode.PROVIDER_ERROR, 502),
                Map.entry(ErrorCode.TIMEOUT, 504),
                Map.entry(ErrorCode.RATE_LIMITED, 429),
                Map.entry(ErrorCode.VECTOR_STORE_FAILURE, 500),
                Map.entry(ErrorCode.MCP_FAILURE, 500),
                Map.entry(ErrorCode.TOOL_FAILURE, 500),
                Map.entry(ErrorCode.RESOURCE_NOT_FOUND, 404),
                Map.entry(ErrorCode.CONFLICT, 409),
                Map.entry(ErrorCode.EXTERNAL_SERVICE_FAILURE, 502),
                Map.entry(ErrorCode.INTERNAL_ERROR, 500)
        );

        Stream.of(ErrorCode.values()).forEach(errorCode -> {
            int status = errorCode.getDefaultHttpStatus();
            assertTrue(status >= 400 && status <= 504,
                    "Status for " + errorCode + " should be in range 400..504, was: " + status);
            assertEquals(expectedStatuses.get(errorCode), status,
                    "Unexpected defaultHttpStatus for " + errorCode);
        });
    }

    @Test
    public void swBpmJsonApiExceptionSubtypesInstantiateWithCorrectErrorCode() {
        SwConflictException conflictEx = new SwConflictException("conflict msg");
        assertEquals(ErrorCode.CONFLICT, conflictEx.getCode());
        assertEquals("conflict msg", conflictEx.getMessage());

        SwExternalServiceException externalEx = new SwExternalServiceException("external msg");
        assertEquals(ErrorCode.EXTERNAL_SERVICE_FAILURE, externalEx.getCode());
        assertEquals("external msg", externalEx.getMessage());

        SwResourceNotFoundException notFoundEx = new SwResourceNotFoundException("not found msg");
        assertEquals(ErrorCode.RESOURCE_NOT_FOUND, notFoundEx.getCode());
        assertEquals("not found msg", notFoundEx.getMessage());

        SwUnauthorizedException unauthorizedEx = new SwUnauthorizedException("unauthorized msg");
        assertEquals(ErrorCode.AUTHENTICATION_FAILURE, unauthorizedEx.getCode());
        assertEquals("unauthorized msg", unauthorizedEx.getMessage());

        SwValidationException validationEx = new SwValidationException("validation msg");
        assertEquals(ErrorCode.VALIDATION_ERROR, validationEx.getCode());
        assertEquals("validation msg", validationEx.getMessage());
    }

    @Test
    public void swBpmJsonApiExceptionSubtypesWithCauseConstructors() {
        Throwable cause = new RuntimeException("root cause");

        SwConflictException conflictEx = new SwConflictException("msg", cause);
        assertEquals(ErrorCode.CONFLICT, conflictEx.getCode());
        assertEquals(cause, conflictEx.getCause());

        SwConflictException conflictCauseOnly = new SwConflictException(cause);
        assertEquals(ErrorCode.CONFLICT, conflictCauseOnly.getCode());
        assertEquals(cause, conflictCauseOnly.getCause());

        SwConflictException conflictFull = new SwConflictException("msg", cause, true, true);
        assertEquals(ErrorCode.CONFLICT, conflictFull.getCode());
        assertEquals("msg", conflictFull.getMessage());
        assertEquals(cause, conflictFull.getCause());
    }

    @Test
    public void apiErrorTimestampIsNotNullWhenNull() {
        ApiError apiError = new ApiError(
                null,
                404,
                ErrorCode.RESOURCE_NOT_FOUND,
                "test message",
                "/api/test"
        );

        assertNotNull(apiError.timestamp(), "ApiError timestamp should not be null when constructor receives null");
        assertEquals(404, apiError.status());
        assertEquals(ErrorCode.RESOURCE_NOT_FOUND, apiError.code());
        assertEquals("test message", apiError.message());
        assertEquals("/api/test", apiError.path());
    }

    @Test
    public void apiErrorTimestampPreservesExplicitValue() {
        java.time.Instant explicit = java.time.Instant.parse("2025-01-01T00:00:00Z");
        ApiError apiError = new ApiError(
                explicit,
                500,
                ErrorCode.INTERNAL_ERROR,
                "boom",
                "/boom"
        );

        assertEquals(explicit, apiError.timestamp());
        assertEquals(500, apiError.status());
    }
}
