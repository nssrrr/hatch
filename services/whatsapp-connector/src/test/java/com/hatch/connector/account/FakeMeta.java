package com.hatch.connector.account;

import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;
import java.io.IOException;
import java.io.OutputStream;
import java.io.UncheckedIOException;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Map;
import java.util.StringJoiner;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.ThreadLocalRandom;

// A stand-in for Meta's Graph API on a random local port, answering the two calls connecting makes. Tests add business
// accounts and numbers; any other token or account gets the kind of error Meta sends. Responses carry extra fields, as Meta's do.
class FakeMeta {

    static final String VALID_TOKEN = "valid-token";
    static final String DISPLAY_NUMBER = "+1 555-000-1111";
    static final String VERIFIED_NAME = "Hatch Test";

    // Meta is "down" for this business account: it answers 503
    static final String BROKEN_WABA = "999999";

    private final HttpServer server;
    private final Map<String, List<String>> numbersByWaba = new ConcurrentHashMap<>();
    private final List<String> subscribedWabas = new CopyOnWriteArrayList<>();

    private FakeMeta(HttpServer server) {
        this.server = server;
        server.createContext("/", this::handle);
        server.start();
    }

    static FakeMeta start() {
        try {
            return new FakeMeta(HttpServer.create(new InetSocketAddress("localhost", 0), 0));
        } catch (IOException e) {
            throw new UncheckedIOException("Couldn't start the fake Meta Graph API", e);
        }
    }

    String url() {
        return "http://localhost:" + server.getAddress().getPort();
    }

    String addBusinessAccount() {
        String wabaId = randomId();
        numbersByWaba.put(wabaId, new CopyOnWriteArrayList<>());
        return wabaId;
    }

    String addNumber(String wabaId) {
        String phoneNumberId = randomId();
        numbersByWaba.get(wabaId).add(phoneNumberId);
        return phoneNumberId;
    }

    List<String> subscribedWabas() {
        return subscribedWabas;
    }

    static String randomId() {
        return String.valueOf(ThreadLocalRandom.current().nextLong(100_000_000_000_000L, 999_999_999_999_999L));
    }

    // Paths look like /v27.0/{wabaId}/phone_numbers or /v27.0/{wabaId}/subscribed_apps
    private void handle(HttpExchange exchange) throws IOException {
        String[] path = exchange.getRequestURI().getPath().split("/");
        String wabaId = path[2];
        if (wabaId.equals(BROKEN_WABA)) {
            respond(exchange, 503, error("Service temporarily unavailable"));
            return;
        }
        if (!("Bearer " + VALID_TOKEN).equals(exchange.getRequestHeaders().getFirst("Authorization"))) {
            respond(exchange, 401, error("Invalid OAuth access token - Cannot parse access token"));
            return;
        }
        List<String> numbers = numbersByWaba.get(wabaId);
        if (numbers == null) {
            respond(exchange, 400, error("Unsupported get request. Object with ID '" + wabaId + "' does not exist"));
            return;
        }
        if (path[3].equals("subscribed_apps")) {
            subscribedWabas.add(wabaId);
            respond(exchange, 200, "{\"success\":true}");
            return;
        }
        respond(exchange, 200, phoneNumbers(numbers));
    }

    private static String phoneNumbers(List<String> numbers) {
        StringJoiner data = new StringJoiner(",");
        for (String id : numbers) data.add("{\"verified_name\":\"" + VERIFIED_NAME + "\",\"display_phone_number\":\"" + DISPLAY_NUMBER + "\",\"id\":\"" + id + "\",\"quality_rating\":\"GREEN\"}");
        return "{\"data\":[" + data + "],\"paging\":{\"cursors\":{\"before\":\"QVFI\",\"after\":\"QVFI\"}}}";
    }

    private static String error(String message) {
        return "{\"error\":{\"message\":\"" + message + "\",\"type\":\"OAuthException\",\"code\":190,\"fbtrace_id\":\"AbCdEf\"}}";
    }

    private static void respond(HttpExchange exchange, int status, String json) throws IOException {
        byte[] body = json.getBytes(StandardCharsets.UTF_8);
        exchange.getResponseHeaders().set("Content-Type", "application/json");
        exchange.sendResponseHeaders(status, body.length);
        try (OutputStream out = exchange.getResponseBody()) {
            out.write(body);
        }
    }
}
