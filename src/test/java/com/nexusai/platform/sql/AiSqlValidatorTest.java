package com.nexusai.platform.sql;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class AiSqlValidatorTest {

    private final AiSqlValidator validator = new AiSqlValidator();

    private static final Set<String> ALLOWLIST = Set.of("customers", "orders");

    private static boolean hasWarningContaining(AiSqlValidator.ValidationResult result, String needle) {
        return result.warnings().stream().anyMatch(w -> w.contains(needle));
    }

    @Test
    @DisplayName("a plain SELECT against an allowlisted table is valid and gets a LIMIT appended")
    void validSelectIsValid() {
        AiSqlValidator.ValidationResult result =
                validator.validate("SELECT * FROM customers", ALLOWLIST, 10);

        assertTrue(result.valid(), "expected valid, warnings=" + result.warnings());
        assertTrue(result.warnings().isEmpty(), "expected no warnings, got " + result.warnings());
        assertTrue(result.normalizedSql().contains("LIMIT 10"),
                "normalized SQL should have LIMIT appended: " + result.normalizedSql());
    }

    @Test
    @DisplayName("a banned keyword such as DELETE is rejected with a warning naming the keyword")
    void bannedKeywordIsRejected() {
        AiSqlValidator.ValidationResult result =
                validator.validate("DELETE FROM customers", ALLOWLIST, 10);

        assertFalse(result.valid());
        assertTrue(hasWarningContaining(result, "DELETE"),
                "warning should mention the banned keyword DELETE: " + result.warnings());
    }

    @Test
    @DisplayName("DROP keyword is rejected with a warning naming the keyword")
    void dropKeywordIsRejected() {
        AiSqlValidator.ValidationResult result =
                validator.validate("DROP TABLE customers", ALLOWLIST, 10);

        assertFalse(result.valid());
        assertTrue(hasWarningContaining(result, "DROP"), result.warnings().toString());
    }

    @Test
    @DisplayName("UPDATE keyword is rejected with a warning naming the keyword")
    void updateKeywordIsRejected() {
        AiSqlValidator.ValidationResult result =
                validator.validate("UPDATE customers SET name = 'x'", ALLOWLIST, 10);

        assertFalse(result.valid());
        assertTrue(hasWarningContaining(result, "UPDATE"), result.warnings().toString());
    }

    @Test
    @DisplayName("a semicolon (multiple statements / trailing terminator) is rejected")
    void semicolonIsRejected() {
        AiSqlValidator.ValidationResult result =
                validator.validate("SELECT * FROM customers;", ALLOWLIST, 10);

        assertFalse(result.valid());
        assertTrue(hasWarningContaining(result, "Multiple statements"),
                "expected multiple-statement warning: " + result.warnings());
    }

    @Test
    @DisplayName("line comments are rejected")
    void lineCommentIsRejected() {
        AiSqlValidator.ValidationResult result =
                validator.validate("SELECT * FROM customers -- comment", ALLOWLIST, 10);

        assertFalse(result.valid());
        assertTrue(hasWarningContaining(result, "comments"), result.warnings().toString());
    }

    @Test
    @DisplayName("block comments are rejected")
    void blockCommentIsRejected() {
        AiSqlValidator.ValidationResult result =
                validator.validate("SELECT * FROM customers /* comment */", ALLOWLIST, 10);

        assertFalse(result.valid());
        assertTrue(hasWarningContaining(result, "comments"), result.warnings().toString());
    }

    @Test
    @DisplayName("pg_sleep is rejected")
    void pgSleepIsRejected() {
        AiSqlValidator.ValidationResult result =
                validator.validate("SELECT pg_sleep(10)", ALLOWLIST, 10);

        assertFalse(result.valid());
        assertTrue(hasWarningContaining(result, "Sleep/delay"), result.warnings().toString());
    }

    @Test
    @DisplayName("sleep( is rejected")
    void sleepIsRejected() {
        AiSqlValidator.ValidationResult result =
                validator.validate("SELECT sleep(5) FROM customers", ALLOWLIST, 10);

        assertFalse(result.valid());
        assertTrue(hasWarningContaining(result, "Sleep/delay"), result.warnings().toString());
    }

    @Test
    @DisplayName("a table outside the allowlist produces a warning and is invalid")
    void tableNotInAllowlistProducesWarning() {
        AiSqlValidator.ValidationResult result =
                validator.validate("SELECT * FROM secret_table", ALLOWLIST, 10);

        assertFalse(result.valid());
        assertTrue(hasWarningContaining(result, "secret_table"),
                "warning should name the offending table: " + result.warnings());
        assertTrue(hasWarningContaining(result, "allowlist"), result.warnings().toString());
    }

    @Test
    @DisplayName("a missing LIMIT appends LIMIT <maxRows> to the normalized SQL")
    void missingLimitAppendsMaxRows() {
        AiSqlValidator.ValidationResult result =
                validator.validate("SELECT * FROM customers", ALLOWLIST, 25);

        assertTrue(result.valid(), result.warnings().toString());
        assertTrue(result.normalizedSql().toUpperCase().contains("LIMIT 25"),
                "normalized SQL should append LIMIT 25: " + result.normalizedSql());
    }

    @Test
    @DisplayName("a LIMIT greater than maxRows is capped and flagged")
    void tooLargeLimitIsCapped() {
        AiSqlValidator.ValidationResult result =
                validator.validate("SELECT * FROM customers LIMIT 100", ALLOWLIST, 10);

        assertFalse(result.valid());
        assertTrue(hasWarningContaining(result, "exceeds maxRows"), result.warnings().toString());
        assertTrue(result.normalizedSql().toUpperCase().contains("LIMIT 10"),
                "normalized SQL should be capped to LIMIT 10: " + result.normalizedSql());
    }

    @Test
    @DisplayName("blank SQL is invalid")
    void blankSqlIsInvalid() {
        AiSqlValidator.ValidationResult result = validator.validate("   ", ALLOWLIST, 10);

        assertFalse(result.valid());
        assertTrue(hasWarningContaining(result, "empty"), result.warnings().toString());
    }

    @Test
    @DisplayName("null SQL is invalid")
    void nullSqlIsInvalid() {
        AiSqlValidator.ValidationResult result = validator.validate(null, ALLOWLIST, 10);

        assertFalse(result.valid());
        assertEquals(1, result.warnings().size());
    }
}
