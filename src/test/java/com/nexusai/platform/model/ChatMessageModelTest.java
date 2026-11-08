package com.nexusai.platform.model;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.time.Instant;

import static org.junit.jupiter.api.Assertions.*;

class ChatMessageModelTest {

    @Test
    @DisplayName("ChatRole enum has exactly 4 values: SYSTEM, USER, ASSISTANT, TOOL")
    void chatRoleEnumValuesPresent() {
        ChatRole[] values = ChatRole.values();
        assertEquals(4, values.length, "ChatRole should have exactly 4 values");
        assertEquals(ChatRole.SYSTEM, ChatRole.valueOf("SYSTEM"));
        assertEquals(ChatRole.USER, ChatRole.valueOf("USER"));
        assertEquals(ChatRole.ASSISTANT, ChatRole.valueOf("ASSISTANT"));
        assertEquals(ChatRole.TOOL, ChatRole.valueOf("TOOL"));
    }

    @Test
    @DisplayName("Conversation record has sensible defaults when created with just id")
    void conversationRecordDefaults() {
        Conversation c = new Conversation("conv-defaults", null, null, null, null, null);
        assertEquals("conv-defaults", c.id());
        assertEquals(0, c.messageCount());
        assertNotNull(c.createdAt());
        assertNotNull(c.updatedAt());
        assertEquals(c.createdAt(), c.updatedAt());
    }

    @Test
    @DisplayName("Conversation full-arg constructor preserves all values (including title/userId/messageCount)")
    void conversationFullArgPreservesAllValues() {
        Instant t = Instant.parse("2025-01-01T00:00:00Z");
        Conversation c = new Conversation("conv-full", "Chat Title", "user-99", t, t, 7);
        assertEquals("conv-full", c.id());
        assertEquals("Chat Title", c.title());
        assertEquals("user-99", c.userId());
        assertEquals(7, c.messageCount());
        assertEquals(t, c.createdAt());
        assertEquals(t, c.updatedAt());
    }

    @Test
    @DisplayName("ChatMessage timestamp field is nullable — explicit null accepted")
    void chatMessageTimestampNullable() {
        ChatMessage withNullTs = new ChatMessage(ChatRole.USER, "hi", null);
        assertNull(withNullTs.timestamp(), "timestamp should be null when explicitly set to null");
        assertEquals(ChatRole.USER, withNullTs.role());
        assertEquals("hi", withNullTs.content());
    }

    @Test
    @DisplayName("ChatMessage 2-arg convenience constructor sets timestamp to Instant.now()")
    void chatMessageTwoArgConstructorSetsTimestamp() {
        ChatMessage withTs = new ChatMessage(ChatRole.USER, "hi2");
        assertNotNull(withTs.timestamp(), "2-arg convenience constructor should set timestamp");
        assertTrue(withTs.timestamp() instanceof Instant);
        assertEquals(ChatRole.USER, withTs.role());
        assertEquals("hi2", withTs.content());
    }

    @Test
    @DisplayName("Conversation id may not be null; compact constructor provides defaults")
    void conversationCompactConstructorPopulatesDefaults() {
        Conversation c = new Conversation(null, null, null, null, null, null);
        assertNotNull(c.createdAt());
        assertNotNull(c.updatedAt());
        assertNotNull(c.messageCount());
        assertEquals(0, c.messageCount());
    }
}
