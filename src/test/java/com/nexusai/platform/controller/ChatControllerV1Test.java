package com.nexusai.platform.controller;

import com.nexusai.platform.chat.ChatService;
import com.nexusai.platform.dto.ChatRequest;
import com.nexusai.platform.dto.ChatResponse;
import com.nexusai.platform.dto.ConversationSummaryResponse;
import com.nexusai.platform.dto.StreamingChunkResponse;
import com.nexusai.platform.exception.ErrorCode;
import com.nexusai.platform.service.GeminiService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.ApplicationContext;
import org.springframework.context.annotation.Bean;
import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;
import org.springframework.http.MediaType;
import org.springframework.http.codec.ServerSentEvent;
import org.springframework.security.config.web.server.ServerHttpSecurity;
import org.springframework.security.web.server.SecurityWebFilterChain;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.reactive.server.WebTestClient;
import reactor.core.publisher.Flux;
import reactor.core.publisher.Mono;

import java.time.Instant;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.when;

@SpringBootTest(properties = {
    "spring.autoconfigure.exclude=" +
        "org.springframework.boot.autoconfigure.data.redis.RedisAutoConfiguration," +
        "org.springframework.boot.autoconfigure.data.redis.RedisRepositoriesAutoConfiguration," +
        "org.springframework.boot.autoconfigure.cache.RedisCacheAutoConfiguration," +
        "org.springframework.boot.autoconfigure.security.oauth2.resource.reactive.ReactiveOAuth2ResourceServerAutoConfiguration," +
        "org.springframework.boot.autoconfigure.security.oauth2.client.reactive.ReactiveOAuth2ClientAutoConfiguration," +
        "org.springframework.ai.vectorstore.redis.autoconfigure.RedisVectorStoreAutoConfiguration"
})
@ActiveProfiles("test")
class ChatControllerV1Test {

    @TestConfiguration
    static class PermissiveSecurityConfig {
        @Bean
        @org.springframework.context.annotation.Primary
        @Order(Ordered.HIGHEST_PRECEDENCE)
        public SecurityWebFilterChain testPermissiveSecurityFilterChain(ServerHttpSecurity http) {
            http
                    .csrf(csrf -> csrf.disable())
                    .authorizeExchange(exchanges -> exchanges
                            .anyExchange().permitAll()
                    )
                    .formLogin(formLogin -> formLogin.disable())
                    .httpBasic(httpBasic -> httpBasic.disable());
            return http.build();
        }
    }

    @Autowired
    private ApplicationContext applicationContext;

    private WebTestClient webTestClient;

    @MockitoBean
    private ChatService chatService;

    @MockitoBean
    private GeminiService geminiService;

    @BeforeEach
    void setUpWebTestClient() {
        webTestClient = WebTestClient.bindToApplicationContext(applicationContext)
                .configureClient()
                .build();
    }

    @Test
    @DisplayName("POST /api/v1/chat with empty message returns 400 VALIDATION_ERROR")
    void postV1ChatEmptyMessageReturns400ValidationError() {
        String body = "{\"message\":\"\",\"stream\":false}";

        webTestClient.post()
                .uri("/api/v1/chat")
                .contentType(MediaType.APPLICATION_JSON)
                .bodyValue(body)
                .exchange()
                .expectStatus().isBadRequest()
                .expectBody()
                .jsonPath("$.status").isEqualTo(400)
                .jsonPath("$.code").isEqualTo(ErrorCode.VALIDATION_ERROR.name());
    }

    @Test
    @DisplayName("POST /api/v1/chat with missing body returns 400")
    void postV1ChatMissingBodyReturns400() {
        webTestClient.post()
                .uri("/api/v1/chat")
                .contentType(MediaType.APPLICATION_JSON)
                .exchange()
                .expectStatus().isBadRequest();
    }

    @Test
    @DisplayName("POST /api/v1/chat with valid body returns 200 with answer JSON")
    void postV1ChatValidBodyReturns200WithAnswer() {
        ChatResponse stub = new ChatResponse("answer", "conv-xyz", "gemini-2.5-flash",
                120L, new ChatResponse.TokenUsage(5L, 8L, 13L), null);
        when(chatService.chat(any(ChatRequest.class))).thenReturn(Mono.just(stub));

        String body = "{\"message\":\"Hi there\"}";

        webTestClient.post()
                .uri("/api/v1/chat")
                .contentType(MediaType.APPLICATION_JSON)
                .bodyValue(body)
                .exchange()
                .expectStatus().isOk()
                .expectBody()
                .jsonPath("$.answer").isEqualTo("answer")
                .jsonPath("$.conversationId").isEqualTo("conv-xyz")
                .jsonPath("$.model").isEqualTo("gemini-2.5-flash")
                .jsonPath("$.usage.totalTokens").isEqualTo(13)
                .jsonPath("$.latencyMs").isEqualTo(120);
    }

    @Test
    @DisplayName("POST /api/v1/chat/stream returns text/event-stream with chunk and done events")
    void postV1ChatStreamReturnsChunkAndDoneEvents() {
        Flux<StreamingChunkResponse> chunks = Flux.just(
                new StreamingChunkResponse("conv-stream-1", 1L, "Hello", false, null),
                new StreamingChunkResponse("conv-stream-1", 2L, " world", false, null),
                new StreamingChunkResponse("conv-stream-1", 3L, "", true, "stop")
        );
        when(chatService.stream(any(ChatRequest.class))).thenReturn(chunks);

        String body = "{\"message\":\"Hi\",\"stream\":true}";

        webTestClient.post()
                .uri("/api/v1/chat/stream")
                .contentType(MediaType.APPLICATION_JSON)
                .accept(MediaType.TEXT_EVENT_STREAM)
                .bodyValue(body)
                .exchange()
                .expectStatus().isOk()
                .expectHeader().contentTypeCompatibleWith(MediaType.TEXT_EVENT_STREAM)
                .returnResult(ServerSentEvent.class)
                .getResponseBody()
                .take(5)
                .collectList()
                .doOnNext(events -> {
                    long chunkEvents = events.stream()
                            .filter(e -> "chunk".equalsIgnoreCase(e.event()))
                            .count();
                    long doneEvents = events.stream()
                            .filter(e -> "done".equalsIgnoreCase(e.event()))
                            .count();
                    assert chunkEvents >= 3 : "Expected >= 3 chunk events, got: " + chunkEvents;
                    assert doneEvents >= 1 : "Expected >= 1 done event, got: " + doneEvents;
                })
                .block();
    }

    @Test
    @DisplayName("POST /api/v1/chat/conversation creates conversation and returns summary")
    void postV1ChatConversationCreatesConversation() {
        ConversationSummaryResponse summary = new ConversationSummaryResponse(
                "conv-new-id", "Untitled", 0, Instant.now(), Instant.now());
        when(chatService.createConversation(any())).thenReturn(Mono.just(summary));

        String body = "{\"title\":\"Untitled\",\"userIdNullable\":null}";

        webTestClient.post()
                .uri("/api/v1/chat/conversation")
                .contentType(MediaType.APPLICATION_JSON)
                .bodyValue(body)
                .exchange()
                .expectStatus().isOk()
                .expectBody()
                .jsonPath("$.id").isEqualTo("conv-new-id")
                .jsonPath("$.messageCount").isEqualTo(0);
    }

    @Test
    @DisplayName("GET /api/v1/chat/conversations/{id} returns conversation summary")
    void getV1ChatConversationByIdReturnsSummary() {
        ConversationSummaryResponse summary = new ConversationSummaryResponse(
                "conv-get-1", "Chat 1", 3, Instant.now(), Instant.now());
        when(chatService.getConversation("conv-get-1")).thenReturn(Mono.just(summary));

        webTestClient.get()
                .uri("/api/v1/chat/conversations/conv-get-1")
                .exchange()
                .expectStatus().isOk()
                .expectBody()
                .jsonPath("$.id").isEqualTo("conv-get-1")
                .jsonPath("$.messageCount").isEqualTo(3);
    }

    @Test
    @DisplayName("DELETE /api/v1/chat/conversations/{id} returns 204")
    void deleteV1ChatConversationReturns204() {
        when(chatService.deleteConversation("conv-del-1")).thenReturn(Mono.empty());

        webTestClient.delete()
                .uri("/api/v1/chat/conversations/conv-del-1")
                .exchange()
                .expectStatus().isNoContent();
    }

    @Test
    @DisplayName("Legacy POST /api/chat/helloGemeni still works")
    void legacyApiChatHelloGemeniStillWorks() {
        when(geminiService.generateContent("Hello")).thenReturn("Hi from legacy");

        String body = "{\"message\":\"Hello\"}";

        webTestClient.post()
                .uri("/api/v1/chat/helloGemeni")
                .contentType(MediaType.APPLICATION_JSON)
                .bodyValue(body)
                .exchange()
                .expectStatus().isOk()
                .expectBody()
                .jsonPath("$.response").isEqualTo("Hi from legacy");
    }

    @Test
    @DisplayName("Legacy POST /api/chat (plain string body) still works")
    void legacyApiChatPlainStringBodyWorks() {
        when(geminiService.generateContent("How are you?")).thenReturn("I am fine, thank you.");

        webTestClient.post()
                .uri("/api/chat")
                .contentType(MediaType.TEXT_PLAIN)
                .bodyValue("How are you?")
                .exchange()
                .expectStatus().isOk()
                .expectBody(String.class)
                .isEqualTo("I am fine, thank you.");
    }
}
