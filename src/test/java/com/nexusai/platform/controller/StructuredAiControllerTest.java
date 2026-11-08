package com.nexusai.platform.controller;

import com.nexusai.platform.dto.ClassifyRequest;
import com.nexusai.platform.dto.ClassifyResponse;
import com.nexusai.platform.dto.ExtractRequest;
import com.nexusai.platform.dto.ExtractResponse;
import com.nexusai.platform.dto.SummarizeRequest;
import com.nexusai.platform.dto.SummarizeResponse;
import com.nexusai.platform.exception.ErrorCode;
import com.nexusai.platform.structured.StructuredAiService;
import com.nexusai.platform.structured.SummarizationMode;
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
class StructuredAiControllerTest {

    @TestConfiguration
    static class PermissiveSecurity {
        @Bean
        @Primary
        @Order(Ordered.HIGHEST_PRECEDENCE)
        public SecurityWebFilterChain testStructuredSecurity(ServerHttpSecurity http) {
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
    private StructuredAiService structuredAiService;

    @BeforeEach
    void setUpWebTestClient() {
        webTestClient = WebTestClient.bindToApplicationContext(applicationContext)
                .configureClient()
                .build();
    }

    @Test
    @DisplayName("POST /api/v1/ai/extract valid request returns 200 + Person")
    void postExtractValidReturns200WithPerson() {
        ExtractResponse.Person p = new ExtractResponse.Person("John Smith", 35, "Software Engineer", null, null, null);
        ExtractResponse resp = new ExtractResponse(p, null, null);
        when(structuredAiService.extract(any(ExtractRequest.class))).thenReturn(Mono.just(resp));

        String body = "{\"text\":\"John Smith is a 35 year old software engineer.\"}";

        webTestClient.post()
                .uri("/api/v1/ai/extract")
                .contentType(MediaType.APPLICATION_JSON)
                .bodyValue(body)
                .exchange()
                .expectStatus().isOk()
                .expectBody()
                .jsonPath("$.person.name").isEqualTo("John Smith")
                .jsonPath("$.person.age").isEqualTo(35)
                .jsonPath("$.person.profession").isEqualTo("Software Engineer");
    }

    @Test
    @DisplayName("POST /api/v1/ai/extract empty text returns 400 VALIDATION_ERROR")
    void postExtractEmptyTextReturns400() {
        webTestClient.post()
                .uri("/api/v1/ai/extract")
                .contentType(MediaType.APPLICATION_JSON)
                .bodyValue("{\"text\":\"\"}")
                .exchange()
                .expectStatus().isBadRequest()
                .expectBody()
                .jsonPath("$.code").isEqualTo(ErrorCode.VALIDATION_ERROR.name());
    }

    @Test
    @DisplayName("POST /api/v1/ai/summarize BULLET mode returns bullets list")
    void postSummarizeBulletModeReturnsBullets() {
        SummarizeResponse resp = new SummarizeResponse(null, SummarizationMode.BULLET,
                List.of("Revenue up 10%", "Costs flat", "Net margin expanded"), null,
                90L, 1000, 45);
        when(structuredAiService.summarize(any(SummarizeRequest.class))).thenReturn(Mono.just(resp));

        String body = "{\"text\":\"long quarterly report text ...\",\"mode\":\"BULLET\",\"maxSentences\":3}";

        webTestClient.post()
                .uri("/api/v1/ai/summarize")
                .contentType(MediaType.APPLICATION_JSON)
                .bodyValue(body)
                .exchange()
                .expectStatus().isOk()
                .expectBody()
                .jsonPath("$.mode").isEqualTo("BULLET")
                .jsonPath("$.bullets.size()").isEqualTo(3)
                .jsonPath("$.bullets[0]").isEqualTo("Revenue up 10%")
                .jsonPath("$.latencyMs").isEqualTo(90);
    }

    @Test
    @DisplayName("POST /api/v1/ai/summarize missing mode returns 400 VALIDATION_ERROR")
    void postSummarizeMissingModeReturns400() {
        webTestClient.post()
                .uri("/api/v1/ai/summarize")
                .contentType(MediaType.APPLICATION_JSON)
                .bodyValue("{\"text\":\"long text ...\"}")
                .exchange()
                .expectStatus().isBadRequest()
                .expectBody()
                .jsonPath("$.code").isEqualTo(ErrorCode.VALIDATION_ERROR.name());
    }

    @Test
    @DisplayName("POST /api/v1/ai/classify returns category HIGH priority 0.92 confidence")
    void postClassifyValidReturnsHighWith92Confidence() {
        ClassifyResponse resp = new ClassifyResponse("AUTHENTICATION", ClassifyResponse.Priority.HIGH,
                0.92, "NEGATIVE", 55L, "Mentioned login failure.");
        when(structuredAiService.classify(any(ClassifyRequest.class))).thenReturn(Mono.just(resp));

        String body = "{\"text\":\"I cannot login to my account. It says wrong password 5 times.\"," +
                "\"allowedCategories\":[\"AUTHENTICATION\",\"BILLING\",\"SUPPORT\"]}";

        webTestClient.post()
                .uri("/api/v1/ai/classify")
                .contentType(MediaType.APPLICATION_JSON)
                .bodyValue(body)
                .exchange()
                .expectStatus().isOk()
                .expectBody()
                .jsonPath("$.category").isEqualTo("AUTHENTICATION")
                .jsonPath("$.priority").isEqualTo("HIGH")
                .jsonPath("$.confidence").isEqualTo(0.92)
                .jsonPath("$.latencyMs").isEqualTo(55);
    }

    @Test
    @DisplayName("POST /api/v1/ai/classify empty body returns 400")
    void postClassifyEmptyBodyReturns400() {
        webTestClient.post()
                .uri("/api/v1/ai/classify")
                .contentType(MediaType.APPLICATION_JSON)
                .exchange()
                .expectStatus().isBadRequest();
    }
}
