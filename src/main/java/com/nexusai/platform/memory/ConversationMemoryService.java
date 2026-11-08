package com.nexusai.platform.memory;

import com.nexusai.platform.dto.ConversationSummaryResponse;
import com.nexusai.platform.model.ChatMessage;
import com.nexusai.platform.model.Conversation;
import reactor.core.publisher.Flux;
import reactor.core.publisher.Mono;

import java.util.List;

public interface ConversationMemoryService {

    Mono<Conversation> getOrCreate(String conversationId, String userIdNullable);

    Mono<Void> append(String conversationId, ChatMessage message);

    Mono<List<ChatMessage>> history(String conversationId, int limit);

    Mono<Void> delete(String conversationId);

    Flux<ConversationSummaryResponse> list(String userIdNullable, int limit, int offset);

    Mono<ConversationSummaryResponse> getSummary(String conversationId);

    Mono<Long> ttl(String conversationId);
}
