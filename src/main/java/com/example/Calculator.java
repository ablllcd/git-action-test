package com.example;

/**
 * 一个最小的计算器，用来给 CI 流水线提供"可编译、可测试、可打包"的东西。
 * 等学到第三章，还会故意把它改坏一次，看 PR 上的红灯。
 */
public class Calculator {

    public int add(int a, int b) {
        return a + b;
    }

    public int subtract(int a, int b) {
        return a - b;
    }

    public int multiply(int a, int b) {
        return a * b;
    }

    public int divide(int a, int b) {
        if (b == 0) {
            throw new IllegalArgumentException("division by zero");
        }
        return a / b;
    }

    public static void main(String[] args) {
        Calculator c = new Calculator();
        System.out.println("1 + 2 = " + c.add(1, 2));
    }
}
