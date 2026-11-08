package com.nexusai.platform.config;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.ActiveProfiles;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;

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
class ConfigurationPropertiesBindingTest {

    @Autowired
    private AiProperties aiProperties;

    @Autowired
    private MemoryProperties memoryProperties;

    @Autowired
    private RagProperties ragProperties;

    @Autowired
    private McpProperties mcpProperties;

    @Autowired
    private JwtProperties jwtProperties;

    @Autowired
    private RateLimitProperties rateLimitProperties;

    @Test
    public void aiPropertiesBindsOk() {
        assertNotNull(aiProperties, "AiProperties should not be null");
        assertEquals("google-genai", aiProperties.provider());
        assertNotNull(aiProperties.chat(), "AiProperties.chat should not be null");
        assertEquals(30000L, aiProperties.chat().timeoutMs());
        assertEquals(10, aiProperties.chat().maxToolCallsPerRequest());
    }

    @Test
    public void memoryPropertiesBindsOk() {
        assertNotNull(memoryProperties, "MemoryProperties should not be null");
        assertEquals(20, memoryProperties.maxMessages());
        assertEquals(3600L, memoryProperties.ttlSeconds());
    }

    @Test
    public void ragPropertiesBindsOk() {
        assertNotNull(ragProperties, "RagProperties should not be null");
        assertNotNull(ragProperties.chunking(), "RagProperties.chunking should not be null");
        assertEquals(256, ragProperties.chunking().chunkSize());
        assertEquals(32, ragProperties.chunking().overlap());
        assertEquals(3, ragProperties.topKDefault());
    }

    @Test
    public void jwtPropertiesBindsOk() {
        assertNotNull(jwtProperties, "JwtProperties should not be null");
        assertEquals("nexus-ai-platform-test", jwtProperties.issuer());
        assertEquals("nexus-ai-platform-test", jwtProperties.audience());
        assertEquals("test-secret-change-me-in-prod-0123456789ABCDEF", jwtProperties.secret());
        assertEquals(3600L, jwtProperties.expireSeconds());
    }

    @Test
    public void rateLimitPropertiesBindsOk() {
        assertNotNull(rateLimitProperties, "RateLimitProperties should not be null");
        assertEquals(9999, rateLimitProperties.defaultsRequestsPerMinute());
        assertNotNull(rateLimitProperties.chat(), "RateLimitProperties.chat should not be null");
        assertEquals(9999, rateLimitProperties.chat().requestsPerMinute());
        assertNotNull(rateLimitProperties.rag(), "RateLimitProperties.rag should not be null");
        assertEquals(9999, rateLimitProperties.rag().requestsPerMinute());
        assertNotNull(rateLimitProperties.embeddings(), "RateLimitProperties.embeddings should not be null");
        assertEquals(9999, rateLimitProperties.embeddings().requestsPerMinute());
    }

    @Test
    public void mcpPropertiesBindsOk() {
        assertNotNull(mcpProperties, "McpProperties should not be null");
        assertNotNull(mcpProperties.servers(), "McpProperties.servers should not be null");
        assertEquals(0, mcpProperties.servers().size());
    }
}
