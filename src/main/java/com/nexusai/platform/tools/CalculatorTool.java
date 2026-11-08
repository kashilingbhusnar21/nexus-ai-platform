package com.nexusai.platform.tools;

import com.nexusai.platform.exception.ErrorCode;
import com.nexusai.platform.exception.SwValidationException;
import lombok.RequiredArgsConstructor;
import org.springframework.ai.tool.annotation.Tool;
import org.springframework.ai.tool.annotation.ToolParam;
import org.springframework.stereotype.Component;

import java.util.Objects;

@Component
@RequiredArgsConstructor
public class CalculatorTool {

    private final ToolExecutionTracker tracker;

    @Tool(name = "calculator_add", description = "Add two numeric operands a and b together and return their sum. Use for any addition computation.")
    public Double add(
            @ToolParam(description = "First numeric operand (augend)", required = true) Double a,
            @ToolParam(description = "Second numeric operand (addend)", required = true) Double b) {
        long start = System.nanoTime();
        validateNotNull(a, "a");
        validateNotNull(b, "b");
        Double result = a + b;
        tracker.record("calculator_add",
                "{\"a\":" + a + ",\"b\":" + b + "}",
                String.valueOf(result),
                (System.nanoTime() - start) / 1_000_000L);
        return result;
    }

    @Tool(name = "calculator_subtract", description = "Subtract operand b from a and return the difference (a - b). Use for subtraction computations.")
    public Double subtract(
            @ToolParam(description = "First numeric operand (minuend)", required = true) Double a,
            @ToolParam(description = "Second numeric operand (subtrahend)", required = true) Double b) {
        long start = System.nanoTime();
        validateNotNull(a, "a");
        validateNotNull(b, "b");
        Double result = a - b;
        tracker.record("calculator_subtract",
                "{\"a\":" + a + ",\"b\":" + b + "}",
                String.valueOf(result),
                (System.nanoTime() - start) / 1_000_000L);
        return result;
    }

    @Tool(name = "calculator_multiply", description = "Multiply two operands and return the product (a * b). Use for multiplication computations.")
    public Double multiply(
            @ToolParam(description = "First numeric operand (multiplicand)", required = true) Double a,
            @ToolParam(description = "Second numeric operand (multiplier)", required = true) Double b) {
        long start = System.nanoTime();
        validateNotNull(a, "a");
        validateNotNull(b, "b");
        Double result = a * b;
        tracker.record("calculator_multiply",
                "{\"a\":" + a + ",\"b\":" + b + "}",
                String.valueOf(result),
                (System.nanoTime() - start) / 1_000_000L);
        return result;
    }

    @Tool(name = "calculator_divide", description = "Divide operand a by b and return the quotient (a / b). Throws validation error when divisor is zero.")
    public Double divide(
            @ToolParam(description = "Dividend (a)", required = true) Double a,
            @ToolParam(description = "Divisor (b), must NOT be zero", required = true) Double b) {
        long start = System.nanoTime();
        validateNotNull(a, "a");
        validateNotNull(b, "b");
        if (Math.abs(b) < 1e-12) {
            SwValidationException ex = new SwValidationException(
                    "Division by zero: divisor 'b' must be a non-zero numeric value");
            tracker.record("calculator_divide",
                    "{\"a\":" + a + ",\"b\":" + b + "}",
                    "{\"error\":\"DIVISION_BY_ZERO\"}",
                    (System.nanoTime() - start) / 1_000_000L);
            throw ex;
        }
        Double result = a / b;
        tracker.record("calculator_divide",
                "{\"a\":" + a + ",\"b\":" + b + "}",
                String.valueOf(result),
                (System.nanoTime() - start) / 1_000_000L);
        return result;
    }

    @Tool(name = "calculator_power", description = "Return a raised to the exponent power (a^b). Use for exponentiation computations.")
    public Double power(
            @ToolParam(description = "Base value", required = true) Double a,
            @ToolParam(description = "Exponent value", required = true) Double b) {
        long start = System.nanoTime();
        validateNotNull(a, "a");
        validateNotNull(b, "b");
        Double result = Math.pow(a, b);
        tracker.record("calculator_power",
                "{\"a\":" + a + ",\"b\":" + b + "}",
                String.valueOf(result),
                (System.nanoTime() - start) / 1_000_000L);
        return result;
    }

    @Tool(name = "calculator_sqrt", description = "Return the positive square root of a non-negative number. Throws validation error for negative input.")
    public Double sqrt(
            @ToolParam(description = "Non-negative numeric radicand", required = true) Double a) {
        long start = System.nanoTime();
        validateNotNull(a, "a");
        if (a < 0) {
            SwValidationException ex = new SwValidationException(
                    "Square root of negative number is not defined: a=" + a);
            tracker.record("calculator_sqrt",
                    "{\"a\":" + a + "}",
                    "{\"error\":\"NEGATIVE_RADICAND\"}",
                    (System.nanoTime() - start) / 1_000_000L);
            throw ex;
        }
        Double result = Math.sqrt(a);
        tracker.record("calculator_sqrt",
                "{\"a\":" + a + "}",
                String.valueOf(result),
                (System.nanoTime() - start) / 1_000_000L);
        return result;
    }

    private static void validateNotNull(Object value, String name) {
        try {
            Objects.requireNonNull(value, name + " must not be null");
        } catch (NullPointerException e) {
            throw new SwValidationException(
                    "CalculatorTool parameter '" + name + "' is required and must not be null");
        }
    }
}
