package com.nexusai.platform.exception;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.http.server.PathContainer;
import org.springframework.http.server.RequestPath;
import org.springframework.http.server.reactive.ServerHttpRequest;
import org.springframework.validation.BindingResult;
import org.springframework.validation.FieldError;
import org.springframework.web.bind.support.WebExchangeBindException;
import org.springframework.web.server.ServerWebExchange;
import reactor.core.publisher.Mono;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class GlobalExceptionHandlerTest {

    private GlobalExceptionHandler handler;

    @Mock
    private ServerWebExchange exchange;

    @Mock
    private ServerHttpRequest request;

    @Mock
    private RequestPath requestPath;

    @Mock
    private PathContainer pathContainer;

    @Mock
    private BindingResult bindingResult;

    @BeforeEach
    public void setUp() {
        handler = new GlobalExceptionHandler();
        when(exchange.getRequest()).thenReturn(request);
        when(request.getPath()).thenReturn(requestPath);
        when(requestPath.pathWithinApplication()).thenReturn(pathContainer);
        when(pathContainer.value()).thenReturn("/api/test");
    }

    @Test
    public void handleSwBpmJsonApiExceptionReturns404WithCorrectApiError() {
        SwResourceNotFoundException exception = new SwResourceNotFoundException("Resource not found");

        Mono<ResponseEntity<ApiError>> result = handler.handleSwBpmJsonApiException(exception, exchange);
        ResponseEntity<ApiError> responseEntity = result.block();

        assertNotNull(responseEntity, "ResponseEntity should not be null");
        assertEquals(HttpStatus.NOT_FOUND, responseEntity.getStatusCode());
        assertNotNull(responseEntity.getBody(), "Response body should not be null");

        ApiError body = responseEntity.getBody();
        assertNotNull(body.timestamp(), "ApiError timestamp should not be null");
        assertEquals(404, body.status());
        assertEquals(ErrorCode.RESOURCE_NOT_FOUND, body.code());
        assertEquals("Resource not found", body.message());
        assertEquals("/api/test", body.path());
    }

    @Test
    public void handleSwBpmJsonApiExceptionReturns401WithCorrectApiError() {
        SwUnauthorizedException exception = new SwUnauthorizedException("Unauthorized");

        Mono<ResponseEntity<ApiError>> result = handler.handleSwBpmJsonApiException(exception, exchange);
        ResponseEntity<ApiError> responseEntity = result.block();

        assertNotNull(responseEntity, "ResponseEntity should not be null");
        assertEquals(HttpStatus.UNAUTHORIZED, responseEntity.getStatusCode());
        assertNotNull(responseEntity.getBody(), "Response body should not be null");

        ApiError body = responseEntity.getBody();
        assertEquals(401, body.status());
        assertEquals(ErrorCode.AUTHENTICATION_FAILURE, body.code());
        assertEquals("Unauthorized", body.message());
    }

    @Test
    public void handleWebExchangeBindExceptionReturns400WithCorrectApiError() {
        FieldError fieldError1 = new FieldError("obj", "name", "must not be blank");
        FieldError fieldError2 = new FieldError("obj", "email", "must be a valid email");
        when(bindingResult.getFieldErrors()).thenReturn(List.of(fieldError1, fieldError2));

        WebExchangeBindException exception = new WebExchangeBindException(null, bindingResult);

        Mono<ResponseEntity<ApiError>> result = handler.handleWebExchangeBindException(exception, exchange);
        ResponseEntity<ApiError> responseEntity = result.block();

        assertNotNull(responseEntity, "ResponseEntity should not be null");
        assertEquals(HttpStatus.BAD_REQUEST, responseEntity.getStatusCode());
        assertNotNull(responseEntity.getBody(), "Response body should not be null");

        ApiError body = responseEntity.getBody();
        assertNotNull(body.timestamp(), "ApiError timestamp should not be null");
        assertEquals(400, body.status());
        assertEquals(ErrorCode.VALIDATION_ERROR, body.code());
        assertEquals("name: must not be blank; email: must be a valid email", body.message());
        assertEquals("/api/test", body.path());
    }

    @Test
    public void handleWebExchangeBindExceptionWithSingleFieldError() {
        FieldError fieldError = new FieldError("obj", "age", "must be positive");
        when(bindingResult.getFieldErrors()).thenReturn(List.of(fieldError));

        WebExchangeBindException exception = new WebExchangeBindException(null, bindingResult);

        Mono<ResponseEntity<ApiError>> result = handler.handleWebExchangeBindException(exception, exchange);
        ResponseEntity<ApiError> responseEntity = result.block();

        assertNotNull(responseEntity);
        assertNotNull(responseEntity.getBody());
        assertEquals("age: must be positive", responseEntity.getBody().message());
    }

    @Test
    public void handleExceptionReturns500WithCorrectApiError() {
        Exception exception = new RuntimeException("Something went wrong");
        org.springframework.http.HttpHeaders headers = new org.springframework.http.HttpHeaders();
        headers.set("X-Correlation-Id", "test-cid-123");
        when(request.getHeaders()).thenReturn(headers);

        Mono<ResponseEntity<ApiError>> result = handler.handleException(exception, exchange);
        ResponseEntity<ApiError> responseEntity = result.block();

        assertNotNull(responseEntity, "ResponseEntity should not be null");
        assertEquals(HttpStatus.INTERNAL_SERVER_ERROR, responseEntity.getStatusCode());
        assertNotNull(responseEntity.getBody(), "Response body should not be null");

        ApiError body = responseEntity.getBody();
        assertNotNull(body.timestamp(), "ApiError timestamp should not be null");
        assertEquals(500, body.status());
        assertEquals(ErrorCode.INTERNAL_ERROR, body.code());
        assertEquals("An unexpected error occurred", body.message());
        assertEquals("/api/test", body.path());
    }

    @Test
    public void handleConflictExceptionReturns409() {
        SwConflictException exception = new SwConflictException("Conflict detected");

        Mono<ResponseEntity<ApiError>> result = handler.handleSwBpmJsonApiException(exception, exchange);
        ResponseEntity<ApiError> responseEntity = result.block();

        assertNotNull(responseEntity);
        assertEquals(HttpStatus.CONFLICT, responseEntity.getStatusCode());
        assertNotNull(responseEntity.getBody());
        assertEquals(409, responseEntity.getBody().status());
        assertEquals(ErrorCode.CONFLICT, responseEntity.getBody().code());
    }
}
