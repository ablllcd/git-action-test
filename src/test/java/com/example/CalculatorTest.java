package com.example;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

class CalculatorTest {

    private final Calculator calculator = new Calculator();

    @Test
    @DisplayName("1 + 2 = 3")
    void addsTwoNumbers() {
        assertEquals(3, calculator.add(1, 2));
    }

    @Test
    @DisplayName("7 - 10 = -3，允许负数结果")
    void subtractsTwoNumbers() {
        assertEquals(-3, calculator.subtract(7, 10));
    }

    @Test
    @DisplayName("6 * 7 = 42")
    void multipliesTwoNumbers() {
        assertEquals(42, calculator.multiply(6, 7));
    }

    @Test
    @DisplayName("除以零抛 IllegalArgumentException")
    void divisionByZeroThrows() {
        assertThrows(IllegalArgumentException.class, () -> calculator.divide(1, 0));
    }
}
