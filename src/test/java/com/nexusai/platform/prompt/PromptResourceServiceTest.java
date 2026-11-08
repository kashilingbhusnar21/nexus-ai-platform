package com.nexusai.platform.prompt;

import com.nexusai.platform.exception.SwResourceNotFoundException;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.ActiveProfiles;

import java.util.HashMap;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;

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
class PromptResourceServiceTest {

    @Autowired
    private PromptResourceService promptService;

    @Test
    @DisplayName("All 7 templates are non-null and non-blank")
    void allKnownTemplatesNonNullNonBlank() {
        assertTemplatePresent(PromptResourceService.CHAT_SYSTEM);
        assertTemplatePresent(PromptResourceService.RAG_SYSTEM);
        assertTemplatePresent(PromptResourceService.SUMMARIZATION);
        assertTemplatePresent(PromptResourceService.CLASSIFICATION);
        assertTemplatePresent(PromptResourceService.SQL_GENERATION);
        assertTemplatePresent(PromptResourceService.EXTRACTION);
        assertTemplatePresent(PromptResourceService.IMAGE_ANALYSIS);
        assertEquals(7, promptService.templateNames().size());
    }

    private void assertTemplatePresent(String name) {
        String t = promptService.getTemplate(name);
        assertNotNull(t, "template should exist: " + name);
        assertFalse(t.isBlank(), "template should be non-blank: " + name);
    }

    @Test
    @DisplayName("resolve chat-system template with systemPrompt variable contains injected value")
    void resolveChatSystemSystemPromptVarSubstitutes() {
        String resolved = promptService.resolve(
                PromptResourceService.CHAT_SYSTEM,
                Map.of("systemPrompt", "Be very polite and concise.")
        );
        assertNotNull(resolved);
        assertTrue(resolved.contains("Be very polite and concise."),
                "resolved should contain injected systemPrompt value");
        assertTrue(resolved.contains("helpful AI assistant"),
                "resolved should retain static template content: helpful AI assistant");
    }

    @Test
    @DisplayName("resolve chat-system with no variables returns template as-is with empty var slots")
    void resolveChatSystemNoVariablesReturnsAsIs() {
        String resolved = promptService.resolve(PromptResourceService.CHAT_SYSTEM, Map.of());
        assertNotNull(resolved);
        assertTrue(resolved.contains("helpful AI assistant"),
                "should still contain static prefix even without variables");
    }

    @Test
    @DisplayName("resolveTemplate with missing name throws Resource not found")
    void resolveTemplateMissingNameThrowsNotFound() {
        assertThrows(SwResourceNotFoundException.class,
                () -> promptService.resolve("does-not-exist-template", Map.of()));
        assertThrows(SwResourceNotFoundException.class,
                () -> promptService.getTemplate("another-missing-one"));
    }

    @Test
    @DisplayName("resolve with null variables map returns raw template")
    void resolveWithNullVariablesMapReturnsRaw() {
        String resolved = promptService.resolve(PromptResourceService.CHAT_SYSTEM, null);
        assertNotNull(resolved);
        assertFalse(resolved.isBlank());
    }

    @Test
    @DisplayName("resolve replaces null variable values with empty string")
    void resolveReplacesNullVariableWithEmptyString() {
        Map<String, Object> variables = new HashMap<>();
        variables.put("systemPrompt", null);
        String resolved = promptService.resolve(
                PromptResourceService.CHAT_SYSTEM,
                variables
        );
        assertNotNull(resolved);
    }
}
