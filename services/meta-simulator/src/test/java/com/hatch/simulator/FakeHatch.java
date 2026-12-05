package com.hatch.simulator;

import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.io.UncheckedIOException;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;

// Hatch's webhook endpoint, played by a JDK HttpServer on a random local port. It keeps every request it gets, and
// answers with whatever status the test asks for (200 by default).
public class FakeHatch {

    private final HttpServer server;
    private final List<Received> received = new CopyOnWriteArrayList<>();
    private volatile int answerStatus = 200;

    private FakeHatch(HttpServer server) {
        this.server = server;
        server.createContext("/webhooks/meta", this::handle);
        server.start();
    }

    public static FakeHatch start() {
        try {
            return new FakeHatch(HttpServer.create(new InetSocketAddress("localhost", 0), 0));
        } catch (IOException e) {
            throw new UncheckedIOException("Couldn't start the fake Hatch webhook endpoint", e);
        }
    }

    public String webhookUrl() {
        return "http://localhost:" + server.getAddress().getPort() + "/webhooks/meta";
    }

    public void answerWith(int status) {
        answerStatus = status;
    }

    public List<Received> received() {
        return received;
    }

    public void reset() {
        received.clear();
        answerStatus = 200;
    }

    private void handle(HttpExchange exchange) throws IOException {
        byte[] body;
        try (InputStream in = exchange.getRequestBody()) {
            body = in.readAllBytes();
        }
        received.add(new Received(body, exchange.getRequestHeaders().getFirst("X-Hub-Signature-256"), exchange.getRequestHeaders().getFirst("Content-Type")));
        byte[] answer = (answerStatus == 200 ? "" : "{\"detail\":\"refused by the fake Hatch\"}").getBytes(StandardCharsets.UTF_8);
        exchange.sendResponseHeaders(answerStatus, answer.length == 0 ? -1 : answer.length);
        try (OutputStream out = exchange.getResponseBody()) {
            out.write(answer);
        }
    }

    public record Received(byte[] body, String signature, String contentType) {

        public String text() {
            return new String(body, StandardCharsets.UTF_8);
        }
    }
}
