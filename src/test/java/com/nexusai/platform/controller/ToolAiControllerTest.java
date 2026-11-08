package com.nexusai.platform.controller;

import com.nexusai.platform.dto.ToolChatRequest;
import com.nexusai.platform.dto.ToolChatResponse;
import com.nexusai.platform.exception.ErrorCode;
import com.nexusai.platform.tools.ToolAiService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.ApplicationContext;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Primary;
import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;
import org.springframework.http.MediaType;
import org.springframework.security.config.web.server.ServerHttpSecurity;
import org.springframework.security.web.server.SecurityWebFilterChain;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.reactive.server.WebTestClient;
import reactor.core.publisher.Mono;

import java.util.List;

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
class ToolAiControllerTest {

    @TestConfiguration
    static class PermissiveSecurity {
        @Bean
        @Primary
        @Order(Ordered.HIGHEST_PRECEDENCE)
        public SecurityWebFilterChain testToolsSecurity(ServerHttpSecurity http) {
            http.csrf(csrf -> csrf.disable())
                    .authorizeExchange(exchanges -> exchanges.anyExchange().permitAll())
                    .formLogin(formLogin -> formLogin.disable())
                    .httpBasic(httpBasic -> httpBasic.disable());
            return http.build();
        }
    }

    @Autowired
    private ApplicationContext applicationContext;

    private WebTestClient webTestClient;

    @MockitoBean
    private ToolAiService toolAiService;

    @BeforeEach
    void setUpWebTestClient() {
        webTestClient = WebTestClient.bindToApplicationContext(applicationContext)
                .configureClient()
                .build();
    }

    @Test
    @DisplayName("POST /api/v1/ai/tools/chat valid request returns 200 + answer + 2 tool audits")
    void toolsChatValidReturnsAuditAndAnswer() {
        ToolChatResponse resp = new ToolChatResponse(
                "The weather in Dubai is Sunny at 34°C, and a 15% tip on $85 is $12.75 for a total of $97.75.",
                "conv-42",
                "gemini-2.0-flash",
                380L,
                2,
                List.of(
                        new ToolChatResponse.ToolCallRecord(1, "weather_current",
                                "{\"city\":\"Dubai\"}", "{...}", 55L, null),
                        new ToolChatResponse.ToolCallRecord(2, "calculator_multiply",
                                "{\"a\":85,\"b\":0.15}", "12.75", 10L, null)
                ),
                null
        );
        when(toolAiService.chatWithTools(any(ToolChatRequest.class))).thenReturn(Mono.just(resp));

        String body = "{\"message\":\"What's the weather in Dubai and what is 15%% tip on $85?\"," +
                "\"maxToolCalls\":5,\"conversationId\":\"conv-42\"}";

        webTestClient.post()
                .uri("/api/v1/ai/tools/chat")
                .contentType(MediaType.APPLICATION_JSON)
                .bodyValue(body)
                .exchange()
                .expectStatus().isOk()
                .expectBody()
                .jsonPath("$.answer").isEqualTo(resp.answer())
                .jsonPath("$.toolCallCount").isEqualTo(2)
                .jsonPath("$.latencyMs").isEqualTo(380)
                .jsonPath("$.toolCalls.size()").isEqualTo(2)
                .jsonPath("$.toolCalls[0].toolName").isEqualTo("weather_current")
                .jsonPath("$.toolCalls[1].toolName").isEqualTo("calculator_multiply");
    }

    @Test
    @DisplayName("POST /api/v1/ai/tools/chat empty message returns 400 VALIDATION_ERROR")
    void toolsChatEmptyMessage400() {
        webTestClient.post()
                .uri("/api/v1/ai/tools/chat")
                .contentType(MediaType.APPLICATION_JSON)
                .bodyValue("{\"message\":\"\"}")
                .exchange()
                .expectStatus().isBadRequest()
                .expectBody()
                .jsonPath("$.code").isEqualTo(ErrorCode.VALIDATION_ERROR.name());
    }

    @Test
    @DisplayName("POST /api/v1/ai/tools/chat maxToolCalls=21 triggers 400 VALIDATION_ERROR (loop prevention)")
    void toolsChatMaxCalls21BadRequest() {
        String body = "{\"message\":\"Hi\",\"maxToolCalls\":21}";
        webTestClient.post()
                .uri("/api/v1/ai/tools/chat")
                .contentType(MediaType.APPLICATION_JSON)
                .bodyValue(body)
                .exchange()
                .expectStatus().isBadRequest()
                .expectBody()
                .jsonPath("$.code").isEqualTo(ErrorCode.VALIDATION_ERROR.name());
    }

    @Test
    @DisplayName("POST /api/v1/ai/tools/chat empty JSON body returns 400")
    void toolsChatEmptyBodyReturns400() {
        webTestClient.post()
                .uri("/api/v1/ai/tools/chat")
                .contentType(MediaType.APPLICATION_JSON)
                .exchange()
                .expectStatus().isBadRequest();
    }

    @Test
    @DisplayName("POST /api/v1/ai/tools/chat tool error recorded in audit error field")
    void toolsChatToolErrorRecorded() {
        ToolChatResponse resp = new ToolChatResponse(
                "I attempted the calculation but the operation is invalid.",
                "conv-43",
                "gemini-2.0-flash",
                180L,
                1,
                List.of(
                        new ToolChatResponse.ToolCallRecord(1, "calculator_divide",
                                "{\"a\":10,\"b\":0}", null, 12L,
                                "{\"error\":\"DIVISION_BY_ZERO\"}")
                ),
                null
        );
        when(toolAiService.chatWithTools(any(ToolChatRequest.class))).thenReturn(Mono.just(resp));

        webTestClient.post()
                .uri("/api/v1/ai/tools/chat")
                .contentType(MediaType.APPLICATION_JSON)
                .bodyValue("{\"message\":\"Divide 10 by 0\"}")
                .exchange()
                .expectStatus().isOk()
                .expectBody()
                .jsonPath("$.toolCalls[0].toolName").isEqualTo("calculator_divide")
                .jsonPath("$.toolCalls[0].error").exists()
                .jsonPath("$.toolCalls[0].resultJson").doesNotExist();
    }
}
