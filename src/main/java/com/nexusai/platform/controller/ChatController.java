package com.nexusai.platform.controller;

import com.nexusai.platform.chat.ChatService;
import com.nexusai.platform.chat.ChatService.CreateConversationRequest;
import com.nexusai.platform.dto.ChatRequest;
import com.nexusai.platform.dto.ChatResponse;
import com.nexusai.platform.dto.ConversationSummaryResponse;
import com.nexusai.platform.dto.StreamingChunkResponse;
import com.nexusai.platform.service.GeminiService;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.http.codec.ServerSentEvent;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;
import reactor.core.publisher.Flux;
import reactor.core.publisher.Mono;

@RestController
@RequestMapping
@RequiredArgsConstructor
public class ChatController {

    private final GeminiService geminiService;
    private final ChatService chatService;

    @Deprecated(forRemoval = true)
    @PostMapping("/api/chat")
    public ResponseEntity<String> legacyChat(@RequestBody String userPrompt) {
        return ResponseEntity.ok(geminiService.generateContent(userPrompt));
    }

    @Deprecated(forRemoval = true)
    @PostMapping(value = "/api/v1/chat/helloGemeni", consumes = MediaType.APPLICATION_JSON_VALUE, produces = MediaType.APPLICATION_JSON_VALUE)
    public ResponseEntity<LegacyChatResponse> legacyHelloGemeni(@RequestBody LegacyChatRequest request) {
        try {
            if (request.getMessage() == null || request.getMessage().trim().isEmpty()) {
                throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Message cannot be empty");
            }
            String response = geminiService.generateContent(request.getMessage());
            return ResponseEntity.ok(new LegacyChatResponse(response));
        } catch (ResponseStatusException rse) {
            throw rse;
        } catch (Exception e) {
            throw new ResponseStatusException(HttpStatus.INTERNAL_SERVER_ERROR, "Error processing Gemini AI request: " + e.getMessage());
        }
    }

    @Deprecated(forRemoval = true)
    public static class LegacyChatRequest {
        private String message;
        public String getMessage() { return message; }
        public void setMessage(String message) { this.message = message; }
    }

    @Deprecated(forRemoval = true)
    public static class LegacyChatResponse {
        private String response;
        public LegacyChatResponse(String response) { this.response = response; }
        public String getResponse() { return response; }
        public void setResponse(String response) { this.response = response; }
    }

    @PostMapping(value = "/api/v1/chat", consumes = MediaType.APPLICATION_JSON_VALUE, produces = MediaType.APPLICATION_JSON_VALUE)
    public Mono<ResponseEntity<ChatResponse>> chatV1(@RequestBody @Valid ChatRequest req) {
        return chatService.chat(req).map(ResponseEntity::ok);
    }

    @PostMapping(value = "/api/v1/chat/stream", consumes = MediaType.APPLICATION_JSON_VALUE, produces = MediaType.TEXT_EVENT_STREAM_VALUE)
    public Flux<ServerSentEvent<StreamingChunkResponse>> streamV1(@RequestBody @Valid ChatRequest req) {
        return chatService.stream(req)
                .map(chunk -> ServerSentEvent.builder(chunk)
                        .event("chunk")
                        .id(String.valueOf(chunk.sequence()))
                        .build())
                .concatWithValues(ServerSentEvent.<StreamingChunkResponse>builder().event("done").build());
    }

    @PostMapping(value = "/api/v1/chat/conversation", consumes = MediaType.APPLICATION_JSON_VALUE, produces = MediaType.APPLICATION_JSON_VALUE)
    public Mono<ResponseEntity<ConversationSummaryResponse>> createConversation(
            @RequestBody(required = false) CreateConversationRequest request) {
        CreateConversationRequest r = request != null ? request : new CreateConversationRequest(null, null);
        return chatService.createConversation(r).map(ResponseEntity::ok);
    }

    @GetMapping(value = "/api/v1/chat/conversations/{conversationId}", produces = MediaType.APPLICATION_JSON_VALUE)
    public Mono<ResponseEntity<ConversationSummaryResponse>> getConversation(@PathVariable String conversationId) {
        return chatService.getConversation(conversationId).map(ResponseEntity::ok);
    }

    @DeleteMapping(value = "/api/v1/chat/conversations/{conversationId}", produces = MediaType.APPLICATION_JSON_VALUE)
    public Mono<ResponseEntity<Void>> deleteConversation(@PathVariable String conversationId) {
        return chatService.deleteConversation(conversationId)
                .thenReturn(ResponseEntity.noContent().build());
    }
}
