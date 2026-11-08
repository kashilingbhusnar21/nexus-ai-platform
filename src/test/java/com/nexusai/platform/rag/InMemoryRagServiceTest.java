package com.nexusai.platform.rag;

import com.nexusai.platform.config.RagProperties;
import com.nexusai.platform.dto.RagDocumentIngestRequest;
import com.nexusai.platform.dto.RagQueryRequest;
import com.nexusai.platform.dto.RagQueryResponse;
import com.nexusai.platform.exception.SwResourceNotFoundException;
import com.nexusai.platform.prompt.PromptResourceService;
import com.nexusai.platform.resilience.AiResilienceService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.mockito.Mockito;
import org.springframework.ai.chat.client.ChatClient;
import reactor.test.StepVerifier;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.anyMap;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.RETURNS_DEEP_STUBS;
import static org.mockito.Mockito.when;

class InMemoryRagServiceTest {

    private ChatClient.Builder chatClientBuilder;
    private PromptResourceService promptResourceService;
    private InMemoryRagService ragService;

    @BeforeEach
    void setUp() {
        chatClientBuilder = Mockito.mock(ChatClient.Builder.class, RETURNS_DEEP_STUBS);
        promptResourceService = Mockito.mock(PromptResourceService.class);
        RagProperties ragProperties = new RagProperties(new RagProperties.Chunking(64, 8, null), 3, null, null);
        ragService = new InMemoryRagService(chatClientBuilder, promptResourceService, ragProperties, null,
                new AiResilienceService());
    }

    @Test
    @DisplayName("ingestDocument splits long text into multiple chunks using configured chunk size")
    void ingestDocumentSplitsIntoChunks() {
        RagDocumentIngestRequest request = new RagDocumentIngestRequest(
                "A".repeat(160),
                "handbook.txt",
                "text/plain",
                "manual",
                "HR",
                "tenant-a"
        );

        StepVerifier.create(ragService.ingestDocument(request))
                .assertNext(response -> {
                    assertEquals("handbook.txt", response.fileName());
                    assertTrue(response.chunkCount() >= 3);
                })
                .verifyComplete();
    }

    @Test
    @DisplayName("deleteDocument returns not found for unknown id")
    void deleteDocumentUnknownId() {
        StepVerifier.create(ragService.deleteDocument("missing-doc"))
                .expectError(SwResourceNotFoundException.class)
                .verify();
    }

    @Test
    @DisplayName("query returns no-data response when no chunks match")
    void queryReturnsNoDataWhenNoMatchesFound() {
        RagDocumentIngestRequest request = new RagDocumentIngestRequest(
                "This document is about gardening and irrigation techniques.",
                "garden.txt",
                "text/plain",
                "manual",
                "HOME",
                "tenant-a"
        );

        StepVerifier.create(ragService.ingestDocument(request).then(
                        ragService.query(new RagQueryRequest("Explain OAuth2 token exchange", 3, null, "HOME", "tenant-a"))))
                .assertNext(response -> {
                    assertEquals("Sufficient information was not found in the retrieved documents.", response.answer());
                    assertTrue(response.sources().isEmpty());
                    assertEquals(0L, response.generationLatencyMs());
                })
                .verifyComplete();
    }

    @Test
    @DisplayName("query returns cited answer when matching chunks are found")
    void queryReturnsSourcesAndGeneratedAnswer() {
        when(promptResourceService.resolve(eq(PromptResourceService.RAG_SYSTEM), anyMap()))
                .thenReturn("RAG system prompt");
        when(chatClientBuilder.build().prompt().system("RAG system prompt").user("What is the leave policy?").call().content())
                .thenReturn("The leave policy allows 20 paid vacation days per year.");

        RagDocumentIngestRequest request = new RagDocumentIngestRequest(
                "Company leave policy: Employees receive 20 paid vacation days per year and 10 sick days.",
                "employee-handbook.md",
                "text/markdown",
                "employee-handbook",
                "HR",
                "tenant-a"
        );

        StepVerifier.create(ragService.ingestDocument(request).then(
                        ragService.query(new RagQueryRequest("What is the leave policy?", 3, null, "HR", "tenant-a"))))
                .assertNext(response -> {
                    assertEquals("The leave policy allows 20 paid vacation days per year.", response.answer());
                    assertEquals(1, response.sources().size());
                    RagQueryResponse.Source source = response.sources().get(0);
                    assertEquals("employee-handbook.md", source.fileName());
                    assertTrue(source.score() > 0.0d);
                })
                .verifyComplete();
    }

    @Test
    @DisplayName("listDocuments returns created documents in reverse chronological order")
    void listDocumentsReturnsNewestFirst() {
        RagDocumentIngestRequest first = new RagDocumentIngestRequest(
                "Finance policy text",
                "finance.txt",
                "text/plain",
                "finance",
                "FINANCE",
                "tenant-a"
        );
        RagDocumentIngestRequest second = new RagDocumentIngestRequest(
                "HR policy text",
                "hr.txt",
                "text/plain",
                "hr",
                "HR",
                "tenant-a"
        );

        StepVerifier.create(ragService.ingestDocument(first)
                        .then(ragService.ingestDocument(second))
                        .thenMany(ragService.listDocuments())
                        .collectList())
                .assertNext(list -> assertEquals(List.of("hr.txt", "finance.txt"),
                        list.stream().map(document -> document.fileName()).toList()))
                .verifyComplete();
    }
}
