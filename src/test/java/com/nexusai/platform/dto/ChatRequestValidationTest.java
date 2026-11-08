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

class ChatRequestValidationTest {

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
    @DisplayName("All-null ChatRequest has NotBlank violation on message")
    void allNullChatRequestHasNotBlankOnMessage() {
        ChatRequest req = new ChatRequest(null, null, null, null, null, null, false);
        Set<ConstraintViolation<ChatRequest>> violations = validator.validate(req);
        Set<String> annotations = violations.stream()
                .map(v -> v.getConstraintDescriptor().getAnnotation().annotationType().getSimpleName())
                .collect(Collectors.toSet());
        assertTrue(annotations.contains("NotBlank"),
                "Expected NotBlank violation on message, got: " + annotations);
        assertTrue(violations.stream()
                        .anyMatch(v -> "message".equals(v.getPropertyPath().toString())),
                "NotBlank should be on 'message' property");
    }

    @Test
    @DisplayName("Blank string message also violates NotBlank")
    void blankStringMessageViolatesNotBlank() {
        ChatRequest req = new ChatRequest("   ", null, null, null, null, null, false);
        Set<String> annotations = annotationsFor(req, "message");
        assertTrue(annotations.contains("NotBlank"),
                "Expected NotBlank violation for whitespace-only message");
    }

    @Test
    @DisplayName("Message with 10001 chars violates Size(max=10000)")
    void message10001CharsViolatesSizeMax10000() {
        String longMsg = "a".repeat(10001);
        ChatRequest req = new ChatRequest(longMsg, null, null, null, null, null, false);
        Set<String> annotations = annotationsFor(req, "message");
        assertTrue(annotations.contains("Size"),
                "Expected Size violation, got: " + annotations);
    }

    @Test
    @DisplayName("Message with 10000 chars is valid (boundary)")
    void message10000CharsValidBoundary() {
        String longMsg = "a".repeat(10000);
        ChatRequest req = new ChatRequest(longMsg, null, null, null, null, null, false);
        Set<String> ann = annotationsFor(req, "message");
        assertFalse(ann.contains("Size") || ann.contains("NotBlank"),
                "10000 char message should be valid, had: " + ann);
    }

    @Test
    @DisplayName("Temperature 2.5 violates DecimalMax")
    void temperature2_5ViolatesDecimalMax() {
        ChatRequest req = new ChatRequest("hi", null, null, null, 2.5, null, false);
        Set<String> annotations = annotationsFor(req, "temperature");
        assertTrue(annotations.contains("DecimalMax"),
                "Expected DecimalMax violation, got: " + annotations);
    }

    @Test
    @DisplayName("Temperature -0.1 violates DecimalMin")
    void temperatureMinus0_1ViolatesDecimalMin() {
        ChatRequest req = new ChatRequest("hi", null, null, null, -0.1, null, false);
        Set<String> annotations = annotationsFor(req, "temperature");
        assertTrue(annotations.contains("DecimalMin"),
                "Expected DecimalMin violation, got: " + annotations);
    }

    @Test
    @DisplayName("Temperature boundaries 0.0 and 2.0 are valid")
    void temperatureBoundariesValid() {
        ChatRequest low = new ChatRequest("hi", null, null, null, 0.0, null, false);
        ChatRequest high = new ChatRequest("hi", null, null, null, 2.0, null, false);
        assertTrue(annotationsFor(low, "temperature").isEmpty(),
                "0.0 should be valid");
        assertTrue(annotationsFor(high, "temperature").isEmpty(),
                "2.0 should be valid");
    }

    @Test
    @DisplayName("maxTokens 0 violates Min(value=1)")
    void maxTokens0ViolatesMin() {
        ChatRequest req = new ChatRequest("hi", null, null, null, null, 0, false);
        Set<String> annotations = annotationsFor(req, "maxTokens");
        assertTrue(annotations.contains("Min"),
                "Expected Min violation, got: " + annotations);
    }

    @Test
    @DisplayName("maxTokens 99999 violates Max(value=32000)")
    void maxTokens99999ViolatesMax() {
        ChatRequest req = new ChatRequest("hi", null, null, null, null, 99999, false);
        Set<String> annotations = annotationsFor(req, "maxTokens");
        assertTrue(annotations.contains("Max"),
                "Expected Max violation, got: " + annotations);
    }

    @Test
    @DisplayName("maxTokens boundaries 1 and 32000 are valid")
    void maxTokensBoundariesValid() {
        ChatRequest low = new ChatRequest("hi", null, null, null, null, 1, false);
        ChatRequest high = new ChatRequest("hi", null, null, null, null, 32000, false);
        assertTrue(annotationsFor(low, "maxTokens").isEmpty(), "1 should be valid");
        assertTrue(annotationsFor(high, "maxTokens").isEmpty(), "32000 should be valid");
    }

    @Test
    @DisplayName("systemPrompt over 10000 chars violates Size")
    void systemPrompt10001ViolatesSize() {
        String sp = "s".repeat(10001);
        ChatRequest req = new ChatRequest("hi", sp, null, null, null, null, false);
        Set<String> annotations = annotationsFor(req, "systemPrompt");
        assertTrue(annotations.contains("Size"));
    }

    @Test
    @DisplayName("model over 100 chars violates Size")
    void model101CharsViolatesSize() {
        String model = "m".repeat(101);
        ChatRequest req = new ChatRequest("hi", null, null, model, null, null, false);
        Set<String> annotations = annotationsFor(req, "model");
        assertTrue(annotations.contains("Size"));
    }

    private Set<String> annotationsFor(ChatRequest req, String property) {
        return validator.validate(req).stream()
                .filter(v -> property.equals(v.getPropertyPath().toString()))
                .map(v -> v.getConstraintDescriptor().getAnnotation().annotationType().getSimpleName())
                .collect(Collectors.toSet());
    }
}
