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
        // 故意写错：期望 4 而不是 3，用来验证 CI 能拦住红灯（下一个提交会修好）
        assertEquals(4, calculator.add(1, 2));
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
