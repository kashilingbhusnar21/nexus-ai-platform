package com.nexusai.platform.common;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.Mockito;
import org.slf4j.MDC;
import org.springframework.http.HttpHeaders;
import org.springframework.mock.http.server.reactive.MockServerHttpRequest;
import org.springframework.mock.web.server.MockServerWebExchange;
import org.springframework.web.server.ServerWebExchange;
import org.springframework.web.server.WebFilterChain;
import reactor.core.publisher.Mono;
import reactor.test.StepVerifier;

import java.util.concurrent.atomic.AtomicReference;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

class CorrelationIdWebFilterTest {

    private CorrelationIdWebFilter filter;

    @BeforeEach
    public void setUp() {
        filter = new CorrelationIdWebFilter();
        MDC.clear();
    }

    @AfterEach
    public void tearDown() {
        MDC.clear();
    }

    @Test
    public void filterInstanceCreatesSuccessfully() {
        CorrelationIdWebFilter f = new CorrelationIdWebFilter();
        assertNotNull(f);
    }

    @Test
    public void whenHeaderPresentFilterWritesResponseHeader() {
        String expectedCid = "test-correlation-id-42";
        MockServerHttpRequest request = MockServerHttpRequest.get("/api/chat")
                .header(CorrelationIdWebFilter.CORRELATION_ID_HEADER, expectedCid)
                .build();
        MockServerWebExchange exchange = MockServerWebExchange.from(request);

        WebFilterChain chain = mock(WebFilterChain.class);
        when(chain.filter(any(ServerWebExchange.class))).thenReturn(Mono.empty());

        Mono<Void> result = filter.filter(exchange, chain);

        StepVerifier.create(result)
                .verifyComplete();

        HttpHeaders responseHeaders = exchange.getResponse().getHeaders();
        assertTrue(responseHeaders.containsHeader(CorrelationIdWebFilter.CORRELATION_ID_HEADER));
        assertEquals(expectedCid, responseHeaders.getFirst(CorrelationIdWebFilter.CORRELATION_ID_HEADER));
    }

    @Test
    public void whenHeaderMissingGeneratesUuidNotBlank() {
        MockServerHttpRequest request = MockServerHttpRequest.get("/api/chat").build();
        MockServerWebExchange exchange = MockServerWebExchange.from(request);

        WebFilterChain chain = mock(WebFilterChain.class);
        when(chain.filter(any(ServerWebExchange.class))).thenReturn(Mono.empty());

        Mono<Void> result = filter.filter(exchange, chain);

        StepVerifier.create(result)
                .verifyComplete();

        HttpHeaders responseHeaders = exchange.getResponse().getHeaders();
        assertTrue(responseHeaders.containsHeader(CorrelationIdWebFilter.CORRELATION_ID_HEADER));
        String generatedCid = responseHeaders.getFirst(CorrelationIdWebFilter.CORRELATION_ID_HEADER);
        assertNotNull(generatedCid);
        assertFalse(generatedCid.isBlank());
        assertDoesNotThrow(() -> java.util.UUID.fromString(generatedCid));
    }

    @Test
    public void whenHeaderBlankGeneratesUuid() {
        MockServerHttpRequest request = MockServerHttpRequest.get("/api/chat")
                .header(CorrelationIdWebFilter.CORRELATION_ID_HEADER, "   ")
                .build();
        MockServerWebExchange exchange = MockServerWebExchange.from(request);

        WebFilterChain chain = mock(WebFilterChain.class);
        when(chain.filter(any(ServerWebExchange.class))).thenReturn(Mono.empty());

        Mono<Void> result = filter.filter(exchange, chain);

        StepVerifier.create(result)
                .verifyComplete();

        String generatedCid = exchange.getResponse().getHeaders().getFirst(CorrelationIdWebFilter.CORRELATION_ID_HEADER);
        assertNotNull(generatedCid);
        assertFalse(generatedCid.isBlank());
        assertDoesNotThrow(() -> java.util.UUID.fromString(generatedCid));
    }

    @Test
    public void mdcSetInsideChainClearedAfterWithHeader() {
        String expectedCid = "mdc-test-cid-777";
        MockServerHttpRequest request = MockServerHttpRequest.get("/api/mdc")
                .header(CorrelationIdWebFilter.CORRELATION_ID_HEADER, expectedCid)
                .build();
        MockServerWebExchange exchange = MockServerWebExchange.from(request);

        AtomicReference<String> mdcInChain = new AtomicReference<>();
        WebFilterChain chain = ex -> Mono.defer(() -> {
            mdcInChain.set(MDC.get(CorrelationIdWebFilter.MDC_KEY));
            return Mono.empty();
        });

        assertNull(MDC.get(CorrelationIdWebFilter.MDC_KEY), "MDC should be empty before filter");

        Mono<Void> result = filter.filter(exchange, chain);

        StepVerifier.create(result)
                .verifyComplete();

        assertEquals(expectedCid, mdcInChain.get(), "MDC should be set with correlation id inside chain");
        assertNull(MDC.get(CorrelationIdWebFilter.MDC_KEY), "MDC should be cleared after filter completes");
    }

    @Test
    public void mdcSetInsideChainClearedAfterGeneratedUuid() {
        MockServerHttpRequest request = MockServerHttpRequest.get("/api/mdc2").build();
        MockServerWebExchange exchange = MockServerWebExchange.from(request);

        AtomicReference<String> mdcInChain = new AtomicReference<>();
        WebFilterChain chain = ex -> Mono.defer(() -> {
            mdcInChain.set(MDC.get(CorrelationIdWebFilter.MDC_KEY));
            return Mono.empty();
        });

        Mono<Void> result = filter.filter(exchange, chain);

        StepVerifier.create(result)
                .verifyComplete();

        String inChainCid = mdcInChain.get();
        assertNotNull(inChainCid, "MDC should be set inside chain");
        assertFalse(inChainCid.isBlank());
        assertDoesNotThrow(() -> java.util.UUID.fromString(inChainCid));

        String responseCid = exchange.getResponse().getHeaders().getFirst(CorrelationIdWebFilter.CORRELATION_ID_HEADER);
        assertEquals(inChainCid, responseCid, "MDC value inside chain should match response header generated value");
        assertNull(MDC.get(CorrelationIdWebFilter.MDC_KEY), "MDC should be cleared after filter completes");
    }

    @Test
    public void mdcClearedEvenWhenChainErrors() {
        String cid = "error-test-cid";
        MockServerHttpRequest request = MockServerHttpRequest.get("/api/error")
                .header(CorrelationIdWebFilter.CORRELATION_ID_HEADER, cid)
                .build();
        MockServerWebExchange exchange = MockServerWebExchange.from(request);

        AtomicReference<String> mdcInChain = new AtomicReference<>();
        WebFilterChain chain = ex -> Mono.defer(() -> {
            mdcInChain.set(MDC.get(CorrelationIdWebFilter.MDC_KEY));
            return Mono.error(new RuntimeException("chain failed"));
        });

        Mono<Void> result = filter.filter(exchange, chain);

        StepVerifier.create(result)
                .expectError(RuntimeException.class)
                .verify();

        assertEquals(cid, mdcInChain.get());
        assertNull(MDC.get(CorrelationIdWebFilter.MDC_KEY), "MDC should be cleared even when chain errors");
    }
}
