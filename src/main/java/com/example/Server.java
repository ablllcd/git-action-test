package com.example;

import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;
import java.io.IOException;
import java.io.OutputStream;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.util.HashMap;
import java.util.Map;

/**
 * 极简 HTTP 服务，用 JDK 自带的 HttpServer，不引入任何依赖。
 * 有了它，容器起来之后才能被访问，部署才有意义。
 *
 * 端点：
 *   GET /health            健康检查，返回 ok
 *   GET /add?a=1&b=2       返回两数之和
 */
public class Server {

    private final Calculator calculator = new Calculator();

    /** 启动服务，port 传 0 表示随机空闲端口（测试里用）。 */
    public HttpServer start(int port) throws IOException {
        HttpServer server = HttpServer.create(new InetSocketAddress(port), 0);
        server.createContext("/health", exchange -> respond(exchange, 200, "ok"));
        server.createContext("/add", this::handleAdd);
        server.start();
        return server;
    }

    private void handleAdd(HttpExchange exchange) throws IOException {
        Map<String, String> query = parseQuery(exchange.getRequestURI().getQuery());
        try {
            int a = Integer.parseInt(query.getOrDefault("a", "0"));
            int b = Integer.parseInt(query.getOrDefault("b", "0"));
            respond(exchange, 200, String.valueOf(calculator.add(a, b)));
        } catch (NumberFormatException e) {
            respond(exchange, 400, "a and b must be integers");
        }
    }

    private static void respond(HttpExchange exchange, int status, String body) throws IOException {
        byte[] bytes = body.getBytes(StandardCharsets.UTF_8);
        exchange.sendResponseHeaders(status, bytes.length);
        try (OutputStream out = exchange.getResponseBody()) {
            out.write(bytes);
        }
    }

    private static Map<String, String> parseQuery(String raw) {
        Map<String, String> result = new HashMap<>();
        if (raw == null || raw.isEmpty()) {
            return result;
        }
        for (String pair : raw.split("&")) {
            int sep = pair.indexOf('=');
            if (sep > 0) {
                result.put(pair.substring(0, sep), pair.substring(sep + 1));
            }
        }
        return result;
    }

    public static void main(String[] args) throws IOException {
        int port = Integer.parseInt(System.getenv().getOrDefault("PORT", "8080"));
        new Server().start(port);
        System.out.println("listening on http://0.0.0.0:" + port);
    }
}
