package com.nexusai.platform.resilience;

import com.nexusai.platform.exception.ErrorCode;
import com.nexusai.platform.exception.SwBpmJsonApiException;
import com.nexusai.platform.exception.SwExternalServiceException;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;
import org.springframework.util.StringUtils;
import reactor.core.publisher.Flux;
import reactor.core.publisher.Mono;
import reactor.util.retry.Retry;

import java.time.Duration;
import java.util.Set;
import java.util.concurrent.TimeoutException;
import java.util.function.Supplier;

@Slf4j
@Component
public class AiResilienceService {

    private static final Set<String> TRANSIENT_FRAGMENTS = Set.of(
            "timeout", "timed out", "connection reset", "connection refused",
            "502", "503", "504", "429", "too many requests",
            "rate limit", "temporarily unavailable", "server error",
            "unavailable", "reset by peer", "broken pipe"
    );

    private static final int MAX_RETRIES = 2;
    private static final long DEFAULT_TIMEOUT_MS = 30_000L;

    public <T> Mono<T> wrapLlmCall(String operation, Supplier<Mono<T>> supplier) {
        return wrapMono(operation, supplier, MAX_RETRIES, DEFAULT_TIMEOUT_MS);
    }

    /**
     * Guards an LLM call with a configurable timeout plus bounded retries of transient failures.
     * Use for idempotent generation calls (chat, structured output) where re-running is safe.
     */
    public <T> Mono<T> wrapLlmCall(String operation, Supplier<Mono<T>> supplier, long timeoutMs) {
        return wrapMono(operation, supplier, MAX_RETRIES, timeoutMs > 0 ? timeoutMs : DEFAULT_TIMEOUT_MS);
    }

    /**
     * Guards a single attempt with a timeout and consistent error mapping, without retrying.
     * Use for calls with side effects (tool-augmented chat) where a retry could re-trigger tools.
     */
    public <T> Mono<T> wrapOnce(String operation, Supplier<Mono<T>> supplier, long timeoutMs) {
        String op = opName(operation);
        long timeout = timeoutMs > 0 ? timeoutMs : DEFAULT_TIMEOUT_MS;
        return Mono.defer(supplier)
                .timeout(Duration.ofMillis(timeout), Mono.error(timeoutError(op, timeout)))
                .onErrorMap(e -> !(e instanceof SwBpmJsonApiException),
                        e -> new SwExternalServiceException(op + " failed: " + e.getMessage(), e));
    }

    /**
     * Guards a streaming response with an idle timeout. Not retried: partial output may already
     * have been delivered, so restarting the stream would duplicate content for the client.
     */
    public <T> Flux<T> wrapStream(String operation, Supplier<Flux<T>> supplier, long timeoutMs) {
        String op = opName(operation);
        long timeout = timeoutMs > 0 ? timeoutMs : DEFAULT_TIMEOUT_MS;
        return Flux.defer(supplier)
                .timeout(Duration.ofMillis(timeout), Flux.error(timeoutError(op, timeout)))
                .onErrorMap(e -> !(e instanceof SwBpmJsonApiException),
                        e -> new SwExternalServiceException(op + " stream failed: " + e.getMessage(), e));
    }

    public <T> Mono<T> wrapExternalCall(String operation, Supplier<Mono<T>> supplier, long timeoutMs) {
        return wrapMono(operation, supplier, MAX_RETRIES, Math.max(1000L, timeoutMs));
    }

    private <T> Mono<T> wrapMono(String operation, Supplier<Mono<T>> supplier, int retries, long timeoutMs) {
        String op = opName(operation);
        return Mono.defer(supplier)
                .timeout(Duration.ofMillis(timeoutMs), Mono.error(timeoutError(op, timeoutMs)))
                .retryWhen(Retry.backoff(Math.max(0, retries), Duration.ofMillis(120))
                        .filter(this::isTransient)
                        .doBeforeRetry(signal -> log.warn("Retrying {} (attempt {}/{}), cause={}",
                                op, signal.totalRetriesInARow() + 1, retries + 1,
                                signal.failure().getMessage()))
                        .onRetryExhaustedThrow((spec, signal) -> {
                            Throwable cause = signal.failure();
                            return new SwExternalServiceException(op + " failed after retries: " + cause.getMessage(), cause);
                        })
                )
                .onErrorMap(e -> !(e instanceof SwBpmJsonApiException),
                        e -> new SwExternalServiceException(op + " failed: " + e.getMessage(), e));
    }

    private static String opName(String operation) {
        return StringUtils.hasText(operation) ? operation : "unknown";
    }

    private static TimeoutException timeoutError(String op, long timeoutMs) {
        return new TimeoutException(op + " timed out after " + timeoutMs + "ms");
    }

    private boolean isTransient(Throwable t) {
        if (t == null) return false;
        if (t instanceof TimeoutException) return true;
        String m = t.getMessage() != null ? t.getMessage().toLowerCase() : "";
        if (t.getClass().getSimpleName().toLowerCase().contains("timeout")) return true;
        for (String fragment : TRANSIENT_FRAGMENTS) {
            if (m.contains(fragment)) return true;
        }
        Throwable cause = t.getCause();
        if (cause != null && cause != t) {
            String cm = cause.getMessage() != null ? cause.getMessage().toLowerCase() : "";
            for (String fragment : TRANSIENT_FRAGMENTS) {
                if (cm.contains(fragment)) return true;
            }
        }
        return false;
    }
}
