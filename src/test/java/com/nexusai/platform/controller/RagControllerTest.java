package com.nexusai.platform.controller;

import com.nexusai.platform.dto.RagDocumentIngestRequest;
import com.nexusai.platform.dto.RagDocumentResponse;
import com.nexusai.platform.dto.RagQueryRequest;
import com.nexusai.platform.dto.RagQueryResponse;
import com.nexusai.platform.exception.ErrorCode;
import com.nexusai.platform.rag.RagService;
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
import reactor.core.publisher.Flux;
import reactor.core.publisher.Mono;

import java.time.Instant;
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
class RagControllerTest {

    @TestConfiguration
    static class PermissiveSecurity {
        @Bean
        @Primary
        @Order(Ordered.HIGHEST_PRECEDENCE)
        public SecurityWebFilterChain testRagSecurity(ServerHttpSecurity http) {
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
    private RagService ragService;

    @BeforeEach
    void setUpWebTestClient() {
        webTestClient = WebTestClient.bindToApplicationContext(applicationContext)
                .configureClient()
                .build();
    }

    @Test
    @DisplayName("POST /api/v1/rag/documents returns created document metadata")
    void ingestDocumentReturnsMetadata() {
        RagDocumentResponse response = new RagDocumentResponse(
                "doc-1", "employee-handbook.md", "text/markdown", "upload", "HR", "tenant-a", 3, Instant.parse("2026-09-14T10:00:00Z")
        );
        when(ragService.ingestDocument(any(RagDocumentIngestRequest.class))).thenReturn(Mono.just(response));

        webTestClient.post()
                .uri("/api/v1/rag/documents")
                .contentType(MediaType.APPLICATION_JSON)
                .bodyValue("""
                        {
                          "content": "Employees receive 20 vacation days.",
                          "fileName": "employee-handbook.md",
                          "contentType": "text/markdown",
                          "source": "upload",
                          "category": "HR",
                          "tenantId": "tenant-a"
                        }
                        """)
                .exchange()
                .expectStatus().isOk()
                .expectBody()
                .jsonPath("$.documentId").isEqualTo("doc-1")
                .jsonPath("$.chunkCount").isEqualTo(3);
    }

    @Test
    @DisplayName("POST /api/v1/rag/documents with blank content returns validation error")
    void ingestDocumentValidationError() {
        webTestClient.post()
                .uri("/api/v1/rag/documents")
                .contentType(MediaType.APPLICATION_JSON)
                .bodyValue("""
                        {
                          "content": "",
                          "fileName": "employee-handbook.md",
                          "contentType": "text/markdown"
                        }
                        """)
                .exchange()
                .expectStatus().isBadRequest()
                .expectBody()
                .jsonPath("$.code").isEqualTo(ErrorCode.VALIDATION_ERROR.name());
    }

    @Test
    @DisplayName("GET /api/v1/rag/documents returns document list")
    void listDocumentsReturnsDocuments() {
        when(ragService.listDocuments()).thenReturn(Flux.just(
                new RagDocumentResponse("doc-1", "a.txt", "text/plain", "seed", "HR", "tenant-a", 1, Instant.parse("2026-09-14T10:00:00Z"))
        ));

        webTestClient.get()
                .uri("/api/v1/rag/documents")
                .exchange()
                .expectStatus().isOk()
                .expectBody()
                .jsonPath("$[0].documentId").isEqualTo("doc-1");
    }

    @Test
    @DisplayName("POST /api/v1/rag/query returns answer and citations")
    void queryReturnsAnswerAndSources() {
        RagQueryResponse response = new RagQueryResponse(
                "Employees receive 20 paid vacation days.",
                List.of(new RagQueryResponse.Source("doc-1", "employee-handbook.md", null, "doc-1-chunk-1", 2.0d)),
                15L,
                120L
        );
        when(ragService.query(any(RagQueryRequest.class))).thenReturn(Mono.just(response));

        webTestClient.post()
                .uri("/api/v1/rag/query")
                .contentType(MediaType.APPLICATION_JSON)
                .bodyValue("""
                        {
                          "question": "What is the leave policy?",
                          "topK": 3,
                          "category": "HR",
                          "tenantId": "tenant-a"
                        }
                        """)
                .exchange()
                .expectStatus().isOk()
                .expectBody()
                .jsonPath("$.answer").isEqualTo("Employees receive 20 paid vacation days.")
                .jsonPath("$.sources[0].fileName").isEqualTo("employee-handbook.md");
    }

    @Test
    @DisplayName("DELETE /api/v1/rag/documents/{id} returns 204")
    void deleteDocumentReturnsNoContent() {
        when(ragService.deleteDocument("doc-1")).thenReturn(Mono.empty());

        webTestClient.delete()
                .uri("/api/v1/rag/documents/doc-1")
                .exchange()
                .expectStatus().isNoContent();
    }
}
