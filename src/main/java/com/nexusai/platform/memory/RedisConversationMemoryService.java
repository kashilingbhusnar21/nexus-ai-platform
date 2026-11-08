package com.nexusai.platform.memory;

import com.nexusai.platform.config.MemoryProperties;
import com.nexusai.platform.dto.ConversationSummaryResponse;
import com.nexusai.platform.model.ChatMessage;
import com.nexusai.platform.model.Conversation;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.data.redis.core.ReactiveRedisTemplate;
import org.springframework.stereotype.Service;
import reactor.core.publisher.Flux;
import reactor.core.publisher.Mono;

import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.UUID;

@Service
@ConditionalOnProperty(name = "ai.memory.backend", havingValue = "redis")
public class RedisConversationMemoryService implements ConversationMemoryService {

    private static final String META_KEY_PREFIX = "ai:memory:meta:";
    private static final String MESSAGES_KEY_PREFIX = "ai:memory:messages:";

    private final int maxMessages;
    private final Long ttlSeconds;
    private final ReactiveRedisTemplate<String, Object> redisTemplate;

    public RedisConversationMemoryService(MemoryProperties memoryProperties,
                                          ReactiveRedisTemplate<String, Object> redisTemplate) {
        Integer max = memoryProperties.maxMessages();
        this.maxMessages = (max != null && max > 0) ? max : 20;
        this.ttlSeconds = memoryProperties.ttlSeconds();
        this.redisTemplate = redisTemplate;
    }

    private String metaKey(String id) {
        return META_KEY_PREFIX + id;
    }

    private String messagesKey(String id) {
        return MESSAGES_KEY_PREFIX + id;
    }

    private Mono<Boolean> applyTtl(String... keys) {
        if (ttlSeconds == null || ttlSeconds <= 0) {
            return Mono.just(true);
        }
        Duration ttl = Duration.ofSeconds(ttlSeconds);
        return Flux.fromArray(keys)
                .flatMap(key -> redisTemplate.expire(key, ttl))
                .all(Boolean::booleanValue);
    }

    @Override
    public Mono<Conversation> getOrCreate(String conversationId, String userIdNullable) {
        String id = (conversationId != null && !conversationId.isBlank())
                ? conversationId
                : UUID.randomUUID().toString();

        String mk = metaKey(id);
        return redisTemplate.opsForValue().get(mk)
                .cast(Conversation.class)
                .switchIfEmpty(Mono.defer(() -> {
                    Instant now = Instant.now();
                    Conversation newConv = new Conversation(id, null, userIdNullable, now, now, 0);
                    return redisTemplate.opsForValue().set(mk, newConv)
                            .then(applyTtl(mk))
                            .thenReturn(newConv);
                }));
    }

    @Override
    public Mono<Void> append(String conversationId, ChatMessage message) {
        String mk = metaKey(conversationId);
        String msk = messagesKey(conversationId);

        Mono<Conversation> getOrCreateMeta = redisTemplate.opsForValue().get(mk)
                .cast(Conversation.class)
                .switchIfEmpty(Mono.defer(() -> {
                    Instant now = Instant.now();
                    Conversation newConv = new Conversation(conversationId, null, null, now, now, 0);
                    return redisTemplate.opsForValue().set(mk, newConv)
                            .thenReturn(newConv);
                }));

        return getOrCreateMeta.flatMap(conv -> redisTemplate.opsForList().rightPush(msk, message)
                .then(redisTemplate.opsForList().size(msk))
                .flatMap(size -> {
                    long sizeLong = size != null ? size : 0L;
                    if (sizeLong > maxMessages) {
                        return redisTemplate.opsForList().trim(msk, sizeLong - maxMessages, -1)
                                .thenReturn(Math.min(sizeLong, (long) maxMessages));
                    }
                    return Mono.just(sizeLong);
                })
                .flatMap(newSize -> {
                    Conversation updated = new Conversation(
                            conv.id(),
                            conv.title(),
                            conv.userId(),
                            conv.createdAt(),
                            Instant.now(),
                            newSize.intValue()
                    );
                    return redisTemplate.opsForValue().set(mk, updated);
                })
                .then(applyTtl(mk, msk))
                .then());
    }

    @Override
    public Mono<List<ChatMessage>> history(String conversationId, int limit) {
        String msk = messagesKey(conversationId);
        return redisTemplate.opsForList().size(msk)
                .defaultIfEmpty(0L)
                .flatMap(size -> {
                    long start;
                    if (limit > 0 && limit < size) {
                        start = size - limit;
                    } else {
                        start = 0L;
                    }
                    return redisTemplate.opsForList().range(msk, start, -1)
                            .cast(ChatMessage.class)
                            .collectList();
                })
                .onErrorResume(e -> Mono.just(List.of()));
    }

    @Override
    public Mono<Void> delete(String conversationId) {
        String mk = metaKey(conversationId);
        String msk = messagesKey(conversationId);
        return redisTemplate.delete(mk, msk).then();
    }

    @Override
    public Flux<ConversationSummaryResponse> list(String userIdNullable, int limit, int offset) {
        String pattern = META_KEY_PREFIX + "*";
        return redisTemplate.keys(pattern)
                .collectList()
                .flatMapMany(keys -> {
                    if (keys.isEmpty()) {
                        return Flux.empty();
                    }
                    return redisTemplate.opsForValue().multiGet(keys)
                            .flatMapMany(list -> Flux.fromIterable(list)
                                    .cast(Conversation.class)
                                    .filter(c -> userIdNullable == null || userIdNullable.equals(c.userId()))
                                    .sort((a, b) -> b.updatedAt().compareTo(a.updatedAt()))
                                    .skip(offset)
                                    .take(limit)
                                    .map(c -> new ConversationSummaryResponse(
                                            c.id(),
                                            c.title(),
                                            c.messageCount(),
                                            c.createdAt(),
                                            c.updatedAt()
                                    )));
                });
    }

    @Override
    public Mono<ConversationSummaryResponse> getSummary(String conversationId) {
        return redisTemplate.opsForValue().get(metaKey(conversationId))
                .cast(Conversation.class)
                .map(c -> new ConversationSummaryResponse(
                        c.id(),
                        c.title(),
                        c.messageCount(),
                        c.createdAt(),
                        c.updatedAt()
                ));
    }

    @Override
    public Mono<Long> ttl(String conversationId) {
        String mk = metaKey(conversationId);
        return redisTemplate.getExpire(mk)
                .map(Duration::getSeconds)
                .defaultIfEmpty(-1L);
    }
}
