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

import static org.junit.jupiter.api.Assertions.assertTrue;

class RagDtoValidationTest {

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
    @DisplayName("RagDocumentIngestRequest blank content and fileName fail validation")
    void ingestRequestBlankFieldsFail() {
        RagDocumentIngestRequest request = new RagDocumentIngestRequest("", "", "text/plain", null, null, null);
        assertTrue(annotationsFor(validator.validate(request), "content").contains("NotBlank"));
        assertTrue(annotationsFor(validator.validate(request), "fileName").contains("NotBlank"));
    }

    @Test
    @DisplayName("RagQueryRequest blank question fails validation")
    void queryRequestBlankQuestionFails() {
        RagQueryRequest request = new RagQueryRequest(" ", 3, null, null, null);
        assertTrue(annotationsFor(validator.validate(request), "question").contains("NotBlank"));
    }

    @Test
    @DisplayName("RagQueryRequest topK boundaries enforce min and max")
    void queryRequestTopKBoundaries() {
        RagQueryRequest low = new RagQueryRequest("question", 0, null, null, null);
        RagQueryRequest high = new RagQueryRequest("question", 21, null, null, null);
        assertTrue(annotationsFor(validator.validate(low), "topK").contains("Min"));
        assertTrue(annotationsFor(validator.validate(high), "topK").contains("Max"));
    }

    private static Set<String> annotationsFor(Set<? extends ConstraintViolation<?>> violations, String property) {
        return violations.stream()
                .filter(v -> property.equals(v.getPropertyPath().toString()))
                .map(v -> v.getConstraintDescriptor().getAnnotation().annotationType().getSimpleName())
                .collect(Collectors.toSet());
    }
}
