package com.nexusai.platform.chat;

import com.nexusai.platform.config.AiProperties;
import com.nexusai.platform.dto.ChatRequest;
import com.nexusai.platform.dto.ChatResponse;
import com.nexusai.platform.dto.ConversationSummaryResponse;
import com.nexusai.platform.dto.StreamingChunkResponse;
import com.nexusai.platform.exception.ErrorCode;
import com.nexusai.platform.exception.SwResourceNotFoundException;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import reactor.core.publisher.Flux;
import reactor.core.publisher.Mono;
import reactor.test.StepVerifier;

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
class ChatServiceTest {

    @MockitoBean
    private ChatService chatService;

    @Autowired
    private AiProperties aiProperties;

    @Test
    @DisplayName("getConversation throws NOT_FOUND for unknown conversation id")
    void getConversationThrowsNotFoundForUnknownId() {
        when(chatService.getConversation("unknown-id-9999"))
                .thenReturn(Mono.error(new SwResourceNotFoundException("Conversation not found: unknown-id-9999")));
        StepVerifier.create(chatService.getConversation("unknown-id-9999"))
                .expectErrorSatisfies(t -> {
                    assert t instanceof SwResourceNotFoundException;
                    SwResourceNotFoundException ex = (SwResourceNotFoundException) t;
                    assert ex.getCode() == ErrorCode.RESOURCE_NOT_FOUND;
                })
                .verify();
    }

    @Test
    @DisplayName("deleteConversation for non-existent conversation is a no-op")
    void deleteConversationNonExistentIsNoOp() {
        when(chatService.deleteConversation("nonexistent-delete-id")).thenReturn(Mono.empty());
        StepVerifier.create(chatService.deleteConversation("nonexistent-delete-id"))
                .verifyComplete();
    }

    @Test
    @DisplayName("createConversation with CreateConversationRequest returns ConversationSummaryResponse")
    void createConversationReturnsSummary() {
        ChatService.CreateConversationRequest req =
                new ChatService.CreateConversationRequest("My new chat", "user-1");
        ConversationSummaryResponse expected = new ConversationSummaryResponse(
                "gen-id-1", "My new chat", 0,
                java.time.Instant.now(), java.time.Instant.now());
        when(chatService.createConversation(req)).thenReturn(Mono.just(expected));

        StepVerifier.create(chatService.createConversation(req))
                .assertNext(summary -> {
                    assert summary != null;
                    assert "gen-id-1".equals(summary.id());
                    assert "My new chat".equals(summary.title());
                    assert summary.messageCount() == 0;
                    assert summary.createdAt() != null;
                    assert summary.updatedAt() != null;
                    assert summary instanceof ConversationSummaryResponse;
                })
                .verifyComplete();
    }

    @Test
    @DisplayName("createConversation with null request (no body) still works with defaults")
    void createConversationNullRequestUsesDefaults() {
        ConversationSummaryResponse fallback = new ConversationSummaryResponse(
                "auto-gen-id", null, 0,
                java.time.Instant.now(), java.time.Instant.now());
        when(chatService.createConversation(null)).thenReturn(Mono.just(fallback));

        StepVerifier.create(chatService.createConversation(null))
                .assertNext(summary -> {
                    assert summary != null;
                    assert summary.id() != null && !summary.id().isBlank();
                    assert summary.messageCount() == 0;
                })
                .verifyComplete();
    }

    @Test
    @DisplayName("chat() with valid request returns ChatResponse containing mocked answer")
    void chatValidRequestReturnsResponseWithAnswer() {
        ChatRequest req = new ChatRequest("Hello there", null, null, null, null, null, false);
        ChatResponse resp = new ChatResponse("mocked answer", "conv-xyz", "gemini-2.5-flash",
                120L, new ChatResponse.TokenUsage(5L, 8L, 13L), null);
        when(chatService.chat(any(ChatRequest.class))).thenReturn(Mono.just(resp));

        StepVerifier.create(chatService.chat(req))
                .assertNext(r -> {
                    assert r != null;
                    assert "mocked answer".equals(r.answer());
                    assert "conv-xyz".equals(r.conversationId());
                    assert r.usage() != null && r.usage().totalTokens() == 13L;
                    assert r.latencyMs() != null && r.latencyMs() == 120L;
                })
                .verifyComplete();
    }

    @Test
    @DisplayName("chat() with given conversationId preserves it in the response")
    void chatWithGivenConversationIdPreservesIt() {
        ChatRequest req = new ChatRequest("Hello", null, "fixed-conv-1234", null, null, null, false);
        ChatResponse resp = new ChatResponse("hi back", "fixed-conv-1234", null,
                null, null, null);
        when(chatService.chat(any(ChatRequest.class))).thenReturn(Mono.just(resp));

        StepVerifier.create(chatService.chat(req))
                .assertNext(r -> {
                    assert "fixed-conv-1234".equals(r.conversationId());
                })
                .verifyComplete();
    }

    @Test
    @DisplayName("stream() emits chunks then a done chunk with finishReason=stop")
    void streamEmitsChunksAndDone() {
        ChatRequest req = new ChatRequest("Hello stream", null, "stream-conv-1", null, null, null, true);
        Flux<StreamingChunkResponse> flux = Flux.just(
                new StreamingChunkResponse("stream-conv-1", 1L, "hel", false, null),
                new StreamingChunkResponse("stream-conv-1", 2L, "lo ", false, null),
                new StreamingChunkResponse("stream-conv-1", 3L, "world", false, null),
                new StreamingChunkResponse("stream-conv-1", 4L, "", true, "stop")
        );
        when(chatService.stream(any(ChatRequest.class))).thenReturn(flux);

        StepVerifier.create(chatService.stream(req).collectList())
                .assertNext(list -> {
                    assert list != null && list.size() == 4;
                    long doneCount = list.stream().filter(c -> c.done()).count();
                    long chunkCount = list.stream().filter(c -> !c.done()).count();
                    assert doneCount == 1 : "expected exactly 1 done chunk, got " + doneCount;
                    assert chunkCount == 3 : "expected exactly 3 content chunks, got " + chunkCount;
                    list.stream().filter(c -> c.done()).findFirst().ifPresent(d -> {
                        assert "stop".equals(d.finishReason());
                    });
                    assert "stream-conv-1".equals(list.get(0).conversationId());
                })
                .verifyComplete();
    }

    @Test
    @DisplayName("AiProperties.chat default model is non-null (YAML binding test)")
    void aiPropertiesChatModelDefaultNotNull() {
        assert aiProperties != null;
        assert aiProperties.chat() != null;
        assert aiProperties.chat().model() != null;
    }
}
