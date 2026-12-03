package com.example;

import static org.junit.jupiter.api.Assertions.assertEquals;

import com.sun.net.httpserver.HttpServer;
import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

class ServerTest {

    private final HttpClient client = HttpClient.newHttpClient();
    private HttpServer server;
    private int port;

    @BeforeEach
    void startServer() throws IOException {
        // port 0 = 让系统挑一个空闲端口，避免和本机其它服务冲突
        server = new Server().start(0);
        port = server.getAddress().getPort();
    }

    @AfterEach
    void stopServer() {
        server.stop(0);
    }

    private HttpResponse<String> get(String path) throws IOException, InterruptedException {
        HttpRequest request = HttpRequest.newBuilder(URI.create("http://localhost:" + port + path)).GET().build();
        return client.send(request, HttpResponse.BodyHandlers.ofString());
    }

    @Test
    @DisplayName("GET /health 返回 ok")
    void healthReturnsOk() throws Exception {
        HttpResponse<String> response = get("/health");
        assertEquals(200, response.statusCode());
        assertEquals("ok", response.body());
    }

    @Test
    @DisplayName("GET /add?a=1&b=2 返回 3")
    void addReturnsSum() throws Exception {
        HttpResponse<String> response = get("/add?a=1&b=2");
        assertEquals(200, response.statusCode());
        assertEquals("3", response.body());
    }

    @Test
    @DisplayName("参数不是整数时返回 400")
    void addRejectsBadInput() throws Exception {
        HttpResponse<String> response = get("/add?a=x&b=2");
        assertEquals(400, response.statusCode());
    }
}
