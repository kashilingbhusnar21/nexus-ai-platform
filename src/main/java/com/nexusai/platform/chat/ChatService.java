package com.nexusai.platform.chat;

import com.nexusai.platform.dto.ChatRequest;
import com.nexusai.platform.dto.ChatResponse;
import com.nexusai.platform.dto.ConversationSummaryResponse;
import com.nexusai.platform.dto.StreamingChunkResponse;
import reactor.core.publisher.Flux;
import reactor.core.publisher.Mono;

public interface ChatService {

    Mono<ChatResponse> chat(ChatRequest request);

    Flux<StreamingChunkResponse> stream(ChatRequest request);

    Mono<ConversationSummaryResponse> createConversation(CreateConversationRequest request);

    Mono<ConversationSummaryResponse> getConversation(String conversationId);

    Mono<Void> deleteConversation(String conversationId);

    record CreateConversationRequest(String title, String userIdNullable) {}
}
