package com.nexusai.platform.memory;

import com.nexusai.platform.config.MemoryProperties;
import com.nexusai.platform.dto.ConversationSummaryResponse;
import com.nexusai.platform.model.ChatMessage;
import com.nexusai.platform.model.Conversation;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Service;
import reactor.core.publisher.Flux;
import reactor.core.publisher.Mono;

import java.time.Instant;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.stream.Collectors;

@Service
@ConditionalOnProperty(name = "ai.memory.backend", havingValue = "in-memory", matchIfMissing = true)
public class InMemoryConversationMemoryService implements ConversationMemoryService {

    private final int maxMessages;
    private final Long ttlSeconds;
    private final ConcurrentHashMap<String, Deque<ChatMessage>> messages;
    private final ConcurrentHashMap<String, Conversation> metadata;

    public InMemoryConversationMemoryService(MemoryProperties memoryProperties) {
        Integer max = memoryProperties.maxMessages();
        this.maxMessages = (max != null && max > 0) ? max : 20;
        this.ttlSeconds = memoryProperties.ttlSeconds();
        this.messages = new ConcurrentHashMap<>();
        this.metadata = new ConcurrentHashMap<>();
    }

    @Override
    public Mono<Conversation> getOrCreate(String conversationId, String userIdNullable) {
        return Mono.fromCallable(() -> {
            String id = (conversationId != null && !conversationId.isBlank())
                    ? conversationId
                    : UUID.randomUUID().toString();
            Conversation existing = metadata.get(id);
            if (existing != null) {
                return existing;
            }
            Instant now = Instant.now();
            Conversation newConv = new Conversation(id, null, userIdNullable, now, now, 0);
            metadata.put(id, newConv);
            messages.put(id, new ArrayDeque<>());
            return newConv;
        });
    }

    @Override
    public Mono<Void> append(String conversationId, ChatMessage message) {
        return Mono.fromRunnable(() -> {
            Deque<ChatMessage> deque = messages.computeIfAbsent(conversationId, k -> {
                Instant now = Instant.now();
                metadata.putIfAbsent(conversationId, new Conversation(conversationId, null, null, now, now, 0));
                return new ArrayDeque<>();
            });
            synchronized (deque) {
                while (deque.size() >= maxMessages) {
                    deque.pollFirst();
                }
                deque.addLast(message);
            }
            metadata.computeIfPresent(conversationId, (id, old) ->
                    new Conversation(id, old.title(), old.userId(), old.createdAt(), Instant.now(), deque.size()));
        });
    }

    @Override
    public Mono<List<ChatMessage>> history(String conversationId, int limit) {
        return Mono.fromCallable(() -> {
            Deque<ChatMessage> deque = messages.get(conversationId);
            if (deque == null) {
                return new ArrayList<>();
            }
            synchronized (deque) {
                List<ChatMessage> list = new ArrayList<>(deque);
                int size = list.size();
                int actualLimit = (limit > 0 && limit < size) ? limit : size;
                return list.subList(size - actualLimit, size);
            }
        });
    }

    @Override
    public Mono<Void> delete(String conversationId) {
        return Mono.fromRunnable(() -> {
            messages.remove(conversationId);
            metadata.remove(conversationId);
        });
    }

    @Override
    public Flux<ConversationSummaryResponse> list(String userIdNullable, int limit, int offset) {
        return Flux.defer(() -> {
            int safeLimit = (limit <= 0) ? Integer.MAX_VALUE : limit;
            int safeOffset = Math.max(offset, 0);
            List<Conversation> filtered = metadata.values().stream()
                    .filter(c -> userIdNullable == null || userIdNullable.equals(c.userId()))
                    .sorted((a, b) -> b.updatedAt().compareTo(a.updatedAt()))
                    .skip(safeOffset)
                    .limit(safeLimit)
                    .collect(Collectors.toList());
            return Flux.fromIterable(filtered)
                    .map(c -> new ConversationSummaryResponse(
                            c.id(),
                            c.title(),
                            c.messageCount(),
                            c.createdAt(),
                            c.updatedAt()
                    ));
        });
    }

    @Override
    public Mono<ConversationSummaryResponse> getSummary(String conversationId) {
        return Mono.fromCallable(() -> {
            Conversation c = metadata.get(conversationId);
            if (c == null) {
                return null;
            }
            return new ConversationSummaryResponse(
                    c.id(),
                    c.title(),
                    c.messageCount(),
                    c.createdAt(),
                    c.updatedAt()
            );
        });
    }

    @Override
    public Mono<Long> ttl(String conversationId) {
        return Mono.just(ttlSeconds != null ? ttlSeconds : -1L);
    }
}
