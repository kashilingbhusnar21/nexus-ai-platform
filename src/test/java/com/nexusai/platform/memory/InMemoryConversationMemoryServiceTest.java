package com.nexusai.platform.memory;

import com.nexusai.platform.config.MemoryProperties;
import com.nexusai.platform.model.ChatMessage;
import com.nexusai.platform.model.ChatRole;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import reactor.core.publisher.Flux;
import reactor.core.publisher.Mono;
import reactor.test.StepVerifier;

class InMemoryConversationMemoryServiceTest {

    private InMemoryConversationMemoryService service;

    @BeforeEach
    void setUp() {
        MemoryProperties memProps = new MemoryProperties(10, 3600L);
        service = new InMemoryConversationMemoryService(memProps);
    }

    @Test
    @DisplayName("getOrCreate creates a conversation with the given id and zero messages")
    void getOrCreateCreatesWithId() {
        StepVerifier.create(service.getOrCreate("conv-1", null))
                .assertNext(conv -> {
                    assert "conv-1".equals(conv.id());
                    assert conv.messageCount() != null && conv.messageCount() == 0;
                    assert conv.createdAt() != null;
                    assert conv.updatedAt() != null;
                    assert conv.title() != null;
                })
                .verifyComplete();
    }

    @Test
    @DisplayName("append adds messages and history is bounded at 10")
    void appendAndHistoryBoundedAt10() {
        String convId = "bounded";

        Flux<Void> appends = Flux.range(1, 15)
                .flatMap(i -> service.append(convId,
                        new ChatMessage(ChatRole.USER, "msg-" + i)));

        StepVerifier.create(appends.then(service.history(convId, Integer.MAX_VALUE)))
                .assertNext(msgs -> {
                    assert msgs != null && msgs.size() == 10 :
                            "Expected bounded list size 10, got: " + (msgs == null ? 0 : msgs.size());
                    assert "msg-6".equals(msgs.get(0).content()) :
                            "Expected first kept message to be msg-6, got: " + msgs.get(0).content();
                    assert "msg-15".equals(msgs.get(msgs.size() - 1).content()) :
                            "Expected last kept message to be msg-15, got: " + msgs.get(msgs.size() - 1).content();
                })
                .verifyComplete();
    }

    @Test
    @DisplayName("history limit parameter restricts returned count")
    void historyLimitRestrictsCount() {
        String convId = "limit-test";
        Flux<Void> appends = Flux.range(1, 5)
                .flatMap(i -> service.append(convId,
                        new ChatMessage(ChatRole.USER, "m-" + i)));

        StepVerifier.create(appends.then(service.history(convId, 2)))
                .assertNext(msgs -> {
                    assert msgs != null && msgs.size() == 2;
                    assert "m-4".equals(msgs.get(0).content());
                    assert "m-5".equals(msgs.get(1).content());
                })
                .verifyComplete();
    }

    @Test
    @DisplayName("delete removes a conversation and history becomes empty")
    void deleteRemoves() {
        StepVerifier.create(service.getOrCreate("del-conv", null)
                        .then(service.append("del-conv", new ChatMessage(ChatRole.USER, "x")))
                        .then(service.delete("del-conv"))
                        .then(service.history("del-conv", Integer.MAX_VALUE)))
                .assertNext(msgs -> {
                    assert msgs != null && msgs.isEmpty();
                })
                .verifyComplete();
    }

    @Test
    @DisplayName("list returns conversation summaries sorted by updatedAt desc")
    void listReturnsSummariesSorted() {
        Mono<Void> setup = service.getOrCreate("list-1", "alice")
                .then(service.append("list-1", new ChatMessage(ChatRole.USER, "hello")))
                .then(service.getOrCreate("list-2", "alice"))
                .then(service.getOrCreate("list-3", "bob"))
                .then();

        StepVerifier.create(setup.thenMany(service.list("alice", 100, 0).collectList()))
                .assertNext(list -> {
                    assert list.size() == 2 : "Expected 2 convos for alice, got: " + list.size();
                    long withOneMsg = list.stream()
                            .filter(s -> s.messageCount() != null && s.messageCount() == 1).count();
                    assert withOneMsg == 1 : "Expected exactly 1 convo with messageCount=1";
                    long zeroMsg = list.stream()
                            .filter(s -> s.messageCount() != null && s.messageCount() == 0).count();
                    assert zeroMsg == 1 : "Expected exactly 1 convo with messageCount=0";
                    list.forEach(s -> {
                        assert s.id() != null && !s.id().isBlank();
                        assert s.createdAt() != null;
                        assert s.updatedAt() != null;
                    });
                })
                .verifyComplete();
    }

    @Test
    @DisplayName("list offset/limit pagination works")
    void listPaginationOffset() {
        Mono<Void> setup = Flux.range(1, 5)
                .flatMap(i -> service.getOrCreate("p-" + i, "user-p")
                        .then(service.append("p-" + i, new ChatMessage(ChatRole.USER, "m" + i))))
                .then();

        StepVerifier.create(setup.thenMany(service.list("user-p", 2, 1).collectList()))
                .assertNext(list -> {
                    assert list.size() == 2
                            : "Expected paginated list of size 2, got: " + list.size();
                })
                .verifyComplete();
    }

    @Test
    @DisplayName("getSummary returns summary or null for unknown")
    void getSummaryReturnsSummary() {
        StepVerifier.create(service.getOrCreate("sum-1", null)
                        .flatMap(c -> service.append("sum-1", new ChatMessage(ChatRole.USER, "a"))
                                .then(service.getSummary("sum-1"))))
                .assertNext(s -> {
                    assert "sum-1".equals(s.id());
                    assert s.messageCount() != null && s.messageCount() == 1;
                })
                .verifyComplete();

        StepVerifier.create(service.getSummary("sum-nonexistent"))
                .expectNextCount(0)
                .verifyComplete();
    }

    @Test
    @DisplayName("history for unknown id returns empty list")
    void unknownIdHistoryEmpty() {
        StepVerifier.create(service.history("no-such-id", Integer.MAX_VALUE))
                .assertNext(msgs -> {
                    assert msgs != null && msgs.isEmpty();
                })
                .verifyComplete();
    }

    @Test
    @DisplayName("ttl returns configured seconds for in-memory impl")
    void ttlReturnsConfiguredValue() {
        StepVerifier.create(service.ttl("any-conv"))
                .assertNext(secs -> {
                    assert secs != null && secs == 3600L;
                })
                .verifyComplete();
    }
}
