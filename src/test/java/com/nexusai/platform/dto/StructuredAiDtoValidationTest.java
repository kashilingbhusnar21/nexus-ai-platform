package com.nexusai.platform.dto;

import com.nexusai.platform.structured.SummarizationMode;
import jakarta.validation.ConstraintViolation;
import jakarta.validation.Validation;
import jakarta.validation.Validator;
import jakarta.validation.ValidatorFactory;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Set;
import java.util.stream.Collectors;

import static org.junit.jupiter.api.Assertions.*;

class StructuredAiDtoValidationTest {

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
    @DisplayName("ExtractRequest blank text triggers NotBlank")
    void extractRequestBlankTextNotBlank() {
        ExtractRequest r = new ExtractRequest("   ", null);
        Set<String> anns = annotationsFor(validator.validate(r), "text");
        assertTrue(anns.contains("NotBlank"));
    }

    @Test
    @DisplayName("ExtractRequest 50001 char text triggers Size")
    void extractRequest50001TriggersSize() {
        ExtractRequest r = new ExtractRequest("x".repeat(50001), null);
        Set<String> anns = annotationsFor(validator.validate(r), "text");
        assertTrue(anns.contains("Size"));
    }

    @Test
    @DisplayName("ExtractRequest 50000 char text boundary valid")
    void extractRequestBoundary50kValid() {
        ExtractRequest r = new ExtractRequest("x".repeat(50000), null);
        assertTrue(annotationsFor(validator.validate(r), "text").isEmpty());
    }

    @Test
    @DisplayName("ExtractRequest entityType 201 chars triggers Size")
    void extractRequestEntityType201TriggersSize() {
        ExtractRequest r = new ExtractRequest("valid text", "e".repeat(201));
        Set<String> anns = annotationsFor(validator.validate(r), "entityType");
        assertTrue(anns.contains("Size"));
    }

    @Test
    @DisplayName("SummarizeRequest null text + null mode both fail")
    void summarizeRequestNullFieldsFail() {
        SummarizeRequest r = new SummarizeRequest(null, null, null, null);
        Set<String> textAnns = annotationsFor(validator.validate(r), "text");
        Set<String> modeAnns = annotationsFor(validator.validate(r), "mode");
        assertTrue(textAnns.contains("NotBlank"));
        assertTrue(modeAnns.contains("NotNull"));
    }

    @Test
    @DisplayName("SummarizeRequest 100k+1 chars triggers Size on text")
    void summarizeRequestOver100kTriggersSize() {
        SummarizeRequest r = new SummarizeRequest("a".repeat(100001), SummarizationMode.SHORT, null, null);
        assertTrue(annotationsFor(validator.validate(r), "text").contains("Size"));
    }

    @Test
    @DisplayName("SummarizeRequest maxSentences 0 triggers Min")
    void summarizeRequestMaxSentences0TriggersMin() {
        SummarizeRequest r = new SummarizeRequest("valid text", SummarizationMode.SHORT, null, 0);
        Set<String> anns = annotationsFor(validator.validate(r), "maxSentences");
        assertTrue(anns.contains("Min"));
    }

    @Test
    @DisplayName("SummarizeRequest maxSentences 101 triggers Max")
    void summarizeRequestMaxSentences101TriggersMax() {
        SummarizeRequest r = new SummarizeRequest("valid text", SummarizationMode.SHORT, null, 101);
        Set<String> anns = annotationsFor(validator.validate(r), "maxSentences");
        assertTrue(anns.contains("Max"));
    }

    @Test
    @DisplayName("SummarizeRequest customInstructions 501 chars triggers Size")
    void summarizeRequestCustomInstructions501TriggersSize() {
        SummarizeRequest r = new SummarizeRequest("valid text", SummarizationMode.DETAILED,
                "c".repeat(501), 5);
        assertTrue(annotationsFor(validator.validate(r), "customInstructions").contains("Size"));
    }

    @Test
    @DisplayName("ClassifyRequest blank text triggers NotBlank")
    void classifyRequestBlankTextNotBlank() {
        ClassifyRequest r = new ClassifyRequest("", null);
        assertTrue(annotationsFor(validator.validate(r), "text").contains("NotBlank"));
    }

    @Test
    @DisplayName("ClassifyRequest allowedCategories 51 entries triggers Size")
    void classifyRequest51CategoriesTriggersSize() {
        ClassifyRequest r = new ClassifyRequest("valid", List.of("a").stream()
                .flatMap(x -> java.util.stream.IntStream.range(0, 51).mapToObj(i -> "c" + i))
                .collect(Collectors.toList()));
        Set<String> anns = annotationsFor(validator.validate(r), "allowedCategories");
        assertTrue(anns.contains("Size"));
    }

    private static Set<String> annotationsFor(Set<? extends ConstraintViolation<?>> violations, String property) {
        return violations.stream()
                .filter(v -> property.equals(v.getPropertyPath().toString()))
                .map(v -> v.getConstraintDescriptor().getAnnotation().annotationType().getSimpleName())
                .collect(Collectors.toSet());
    }
}
