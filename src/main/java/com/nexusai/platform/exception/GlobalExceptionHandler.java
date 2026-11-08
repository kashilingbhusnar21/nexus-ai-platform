package com.nexusai.platform.exception;

import com.nexusai.platform.common.CorrelationIdWebFilter;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.http.server.PathContainer;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.bind.support.WebExchangeBindException;
import org.springframework.web.server.MethodNotAllowedException;
import org.springframework.web.server.ResponseStatusException;
import org.springframework.web.server.ServerWebExchange;
import reactor.core.publisher.Mono;

@RestControllerAdvice
public class GlobalExceptionHandler {

    private static final Logger log = LoggerFactory.getLogger(GlobalExceptionHandler.class);

    public GlobalExceptionHandler() {
    }

    @ExceptionHandler(SwBpmJsonApiException.class)
    public Mono<ResponseEntity<ApiError>> handleSwBpmJsonApiException(
            SwBpmJsonApiException exception,
            ServerWebExchange exchange) {
        int httpStatus = exception.getCode().getDefaultHttpStatus();
        ApiError apiError = new ApiError(
                null,
                httpStatus,
                exception.getCode(),
                exception.getMessage(),
                extractPath(exchange)
        );
        return Mono.just(ResponseEntity.status(httpStatus).body(apiError));
    }

    @ExceptionHandler(WebExchangeBindException.class)
    public Mono<ResponseEntity<ApiError>> handleWebExchangeBindException(
            WebExchangeBindException exception,
            ServerWebExchange exchange) {
        String message = exception.getBindingResult().getFieldErrors().stream()
                .map(fieldError -> fieldError.getField() + ": " + fieldError.getDefaultMessage())
                .reduce((a, b) -> a + "; " + b)
                .orElse("Validation failed");
        ApiError apiError = new ApiError(
                null,
                HttpStatus.BAD_REQUEST.value(),
                ErrorCode.VALIDATION_ERROR,
                message,
                extractPath(exchange)
        );
        return Mono.just(ResponseEntity.status(HttpStatus.BAD_REQUEST).body(apiError));
    }

    @ExceptionHandler(MethodNotAllowedException.class)
    public Mono<ResponseEntity<ApiError>> handleMethodNotAllowed(
            MethodNotAllowedException exception,
            ServerWebExchange exchange) {
        ApiError apiError = new ApiError(
                null,
                exception.getStatusCode().value(),
                ErrorCode.INVALID_REQUEST,
                exception.getMessage(),
                extractPath(exchange)
        );
        return Mono.just(ResponseEntity.status(exception.getStatusCode()).body(apiError));
    }

    @ExceptionHandler(ResponseStatusException.class)
    public Mono<ResponseEntity<ApiError>> handleResponseStatusException(
            ResponseStatusException exception,
            ServerWebExchange exchange) {
        ApiError apiError = new ApiError(
                null,
                exception.getStatusCode().value(),
                ErrorCode.INVALID_REQUEST,
                exception.getReason() != null ? exception.getReason() : exception.getMessage(),
                extractPath(exchange)
        );
        return Mono.just(ResponseEntity.status(exception.getStatusCode()).body(apiError));
    }

    @ExceptionHandler(Exception.class)
    public Mono<ResponseEntity<ApiError>> handleException(
            Exception exception,
            ServerWebExchange exchange) {
        String correlationId = exchange.getRequest().getHeaders().getFirst(CorrelationIdWebFilter.CORRELATION_ID_HEADER);
        log.error("Unhandled exception occurred [correlationId={}]", correlationId, exception);
        ApiError apiError = new ApiError(
                null,
                HttpStatus.INTERNAL_SERVER_ERROR.value(),
                ErrorCode.INTERNAL_ERROR,
                "An unexpected error occurred",
                extractPath(exchange)
        );
        return Mono.just(ResponseEntity.status(HttpStatus.INTERNAL_SERVER_ERROR).body(apiError));
    }

    private String extractPath(ServerWebExchange exchange) {
        PathContainer path = exchange.getRequest().getPath().pathWithinApplication();
        return path.value();
    }
}
