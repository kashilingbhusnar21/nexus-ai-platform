package com.nexusai.platform.dto;

import jakarta.validation.ConstraintViolation;
import jakarta.validation.Validation;
import jakarta.validation.Validator;
import jakarta.validation.ValidatorFactory;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.Set;
import java.util.stream.Collectors;

import static org.junit.jupiter.api.Assertions.*;

class ToolAiDtoValidationTest {

    private static ValidatorFactory factory;
    private static Validator validator;

    @BeforeAll
    static void init() {
        factory = Validation.buildDefaultValidatorFactory();
        validator = factory.getValidator();
    }

    @AfterAll
    static void close() {
        factory.close();
    }

    @Test
    @DisplayName("ToolChatRequest blank message triggers NotBlank")
    void toolChatRequestBlankMessage() {
        ToolChatRequest r = new ToolChatRequest("", null, null, null);
        Set<String> anns = annotationsFor(validator.validate(r), "message");
        assertTrue(anns.contains("NotBlank"));
    }

    @Test
    @DisplayName("ToolChatRequest 20001 chars triggers Size on message")
    void toolChatRequestMessageTooLong() {
        ToolChatRequest r = new ToolChatRequest("x".repeat(20001), null, null, 5);
        assertTrue(annotationsFor(validator.validate(r), "message").contains("Size"));
    }

    @Test
    @DisplayName("ToolChatRequest maxToolCalls 0 triggers Min")
    void toolChatRequestMaxCalls0MinFails() {
        ToolChatRequest r = new ToolChatRequest("Hello", null, null, 0);
        Set<String> anns = annotationsFor(validator.validate(r), "maxToolCalls");
        assertTrue(anns.contains("Min"));
    }

    @Test
    @DisplayName("ToolChatRequest maxToolCalls 21 triggers Max (loop prevention)")
    void toolChatRequestMaxCalls21MaxFails() {
        ToolChatRequest r = new ToolChatRequest("Hello", null, null, 21);
        Set<String> anns = annotationsFor(validator.validate(r), "maxToolCalls");
        assertTrue(anns.contains("Max"));
    }

    @Test
    @DisplayName("ToolChatRequest conversationId 81 chars triggers Size")
    void toolChatRequestConvoIdTooLong() {
        ToolChatRequest r = new ToolChatRequest("Hello", null, "c".repeat(81), 3);
        assertTrue(annotationsFor(validator.validate(r), "conversationId").contains("Size"));
    }

    @Test
    @DisplayName("ToolChatRequest systemPrompt 10001 chars triggers Size")
    void toolChatRequestSystemPromptTooLong() {
        ToolChatRequest r = new ToolChatRequest("Hello", "s".repeat(10001), null, 3);
        assertTrue(annotationsFor(validator.validate(r), "systemPrompt").contains("Size"));
    }

    @Test
    @DisplayName("ToolChatRequest valid all defaults passes")
    void toolChatRequestValidAllDefaults() {
        ToolChatRequest r = new ToolChatRequest(
                "What's the weather in Dubai and what is 15% tip on $85?",
                null, null, 5);
        assertTrue(validator.validate(r).isEmpty());
    }

    @Test
    @DisplayName("ToolChatRequest boundary: maxToolCalls=1 passes, 20 passes")
    void toolChatRequestBoundaries() {
        ToolChatRequest r1 = new ToolChatRequest("msg", null, null, 1);
        ToolChatRequest r20 = new ToolChatRequest("msg", null, null, 20);
        assertTrue(validator.validate(r1).isEmpty());
        assertTrue(validator.validate(r20).isEmpty());
    }

    private static Set<String> annotationsFor(Set<? extends ConstraintViolation<?>> violations, String property) {
        return violations.stream()
                .filter(v -> property.equals(v.getPropertyPath().toString()))
                .map(v -> v.getConstraintDescriptor().getAnnotation().annotationType().getSimpleName())
                .collect(Collectors.toSet());
    }
}
