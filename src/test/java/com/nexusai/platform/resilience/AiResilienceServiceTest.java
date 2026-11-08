package com.nexusai.platform.resilience;

import com.nexusai.platform.exception.SwExternalServiceException;
import com.nexusai.platform.exception.SwValidationException;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import reactor.core.publisher.Flux;
import reactor.core.publisher.Mono;
import reactor.test.StepVerifier;

import java.time.Duration;
import java.util.concurrent.atomic.AtomicInteger;

import static org.junit.jupiter.api.Assertions.assertEquals;

class AiResilienceServiceTest {

    private final AiResilienceService resilience = new AiResilienceService();

    @Test
    @DisplayName("wrapLlmCall passes a successful result through unchanged")
    void wrapLlmCallPassesThroughSuccess() {
        StepVerifier.create(resilience.wrapLlmCall("op", () -> Mono.just("ok")))
                .expectNext("ok")
                .verifyComplete();
    }

    @Test
    @DisplayName("wrapLlmCall retries a transient failure and then succeeds")
    void wrapLlmCallRetriesTransientFailureThenSucceeds() {
        AtomicInteger attempts = new AtomicInteger();
        Mono<String> call = resilience.wrapLlmCall("op", () -> Mono.fromCallable(() -> {
            if (attempts.incrementAndGet() < 3) {
                throw new IllegalStateException("connection reset");
            }
            return "ok";
        }));

        StepVerifier.create(call)
                .expectNext("ok")
                .verifyComplete();
        assertEquals(3, attempts.get(), "expected two retries before success");
    }

    @Test
    @DisplayName("wrapLlmCall does not retry a non-transient domain error")
    void wrapLlmCallDoesNotRetryDomainError() {
        AtomicInteger attempts = new AtomicInteger();
        Mono<String> call = resilience.wrapLlmCall("op", () -> Mono.fromCallable(() -> {
            attempts.incrementAndGet();
            throw new SwValidationException("bad input");
        }));

        StepVerifier.create(call)
                .expectError(SwValidationException.class)
                .verify();
        assertEquals(1, attempts.get(), "domain errors must not be retried");
    }

    @Test
    @DisplayName("wrapLlmCall maps an unexpected error to SwExternalServiceException")
    void wrapLlmCallMapsUnexpectedError() {
        Mono<String> call = resilience.wrapLlmCall("op", () -> Mono.error(new IllegalStateException("boom")));

        StepVerifier.create(call)
                .expectError(SwExternalServiceException.class)
                .verify();
    }

    @Test
    @DisplayName("wrapLlmCall times out a never-completing call")
    void wrapLlmCallTimesOutSlowCall() {
        Mono<String> call = resilience.wrapLlmCall("op", Mono::never, 50L);

        StepVerifier.create(call)
                .expectError(SwExternalServiceException.class)
                .verify(Duration.ofSeconds(10));
    }

    @Test
    @DisplayName("wrapOnce does not retry, even for a transient failure")
    void wrapOnceDoesNotRetry() {
        AtomicInteger attempts = new AtomicInteger();
        Mono<String> call = resilience.wrapOnce("op", () -> Mono.fromCallable(() -> {
            attempts.incrementAndGet();
            throw new IllegalStateException("connection reset");
        }), 5_000L);

        StepVerifier.create(call)
                .expectError(SwExternalServiceException.class)
                .verify();
        assertEquals(1, attempts.get(), "wrapOnce must not retry");
    }

    @Test
    @DisplayName("wrapStream forwards every chunk and completes")
    void wrapStreamForwardsChunks() {
        StepVerifier.create(resilience.wrapStream("op", () -> Flux.just("a", "b", "c"), 5_000L))
                .expectNext("a", "b", "c")
                .verifyComplete();
    }

    @Test
    @DisplayName("wrapStream maps a failure to SwExternalServiceException without retrying")
    void wrapStreamMapsFailure() {
        AtomicInteger attempts = new AtomicInteger();
        Flux<String> stream = resilience.wrapStream("op", () -> {
            attempts.incrementAndGet();
            return Flux.error(new IllegalStateException("boom"));
        }, 5_000L);

        StepVerifier.create(stream)
                .expectError(SwExternalServiceException.class)
                .verify();
        assertEquals(1, attempts.get(), "wrapStream must not retry");
    }

    @Test
    @DisplayName("wrapExternalCall maps a non-transient failure to SwExternalServiceException")
    void wrapExternalCallMapsFailure() {
        Mono<String> call = resilience.wrapExternalCall("http.fetch",
                () -> Mono.error(new IllegalStateException("boom")), 1_000L);

        StepVerifier.create(call)
                .expectError(SwExternalServiceException.class)
                .verify();
    }
}
