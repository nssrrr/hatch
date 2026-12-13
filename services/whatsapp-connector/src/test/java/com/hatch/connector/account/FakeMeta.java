package com.hatch.connector.account;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;
import java.io.IOException;
import java.io.OutputStream;
import java.io.UncheckedIOException;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.StringJoiner;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.ThreadLocalRandom;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

// A stand-in for Meta's Graph API on a random local port, answering the calls connecting and sending make. Tests add
// business accounts and numbers; any other token or account gets the kind of error Meta sends. Responses carry extra
// fields, as Meta's do. Public because the sending tests use it too.
public class FakeMeta {

    public static final String VALID_TOKEN = "valid-token";
    static final String DISPLAY_NUMBER = "+1 555-000-1111";
    static final String VERIFIED_NAME = "Hatch Test";

    // Meta is "down" for this business account: it answers 503
    static final String BROKEN_WABA = "999999";

    // Sending to this number, Meta refuses (400), as it does for a recipient a test number may not message
    public static final String NOT_ALLOWED_RECIPIENT = "15550004000";

    // Sending to this number, Meta is "down" (503)
    public static final String UNREACHABLE_RECIPIENT = "15550005030";

    // Meta may answer fewer templates than the limit asks for; this one answers 2 a page, so paging is always exercised
    private static final int TEMPLATES_PER_PAGE = 2;

    // Meta labels token errors text/javascript, though the body is JSON like its other errors (004, Bugs fixed)
    private static final String TOKEN_ERROR_CONTENT_TYPE = "text/javascript; charset=UTF-8";

    private static final JsonMapper JSON = new JsonMapper();

    private final HttpServer server;
    private final Map<String, List<String>> numbersByWaba = new ConcurrentHashMap<>();
    private final List<String> subscribedWabas = new CopyOnWriteArrayList<>();
    private final List<SentText> sentTexts = new CopyOnWriteArrayList<>();
    private final List<SentTemplate> sentTemplates = new CopyOnWriteArrayList<>();
    private final List<SentInteractive> sentInteractives = new CopyOnWriteArrayList<>();
    private final List<String> sendAttempts = new CopyOnWriteArrayList<>();
    private final Map<String, List<String>> templatesByWaba = new ConcurrentHashMap<>();
    private final List<String> expiredTokenWabas = new CopyOnWriteArrayList<>();

    // A text message Meta accepted, with the wamid it answered
    public record SentText(String phoneNumberId, String to, String text, String wamid) {
    }

    // An interactive message Meta accepted: interactive is the request's interactive object, as Hatch sent it
    public record SentInteractive(String phoneNumberId, String to, JsonNode interactive, String wamid) {
    }

    // A template message Meta accepted: template is the request's template object, as Hatch sent it
    public record SentTemplate(String phoneNumberId, String to, JsonNode template, String wamid) {
    }

    private FakeMeta(HttpServer server) {
        this.server = server;
        server.createContext("/", this::handle);
        server.start();
    }

    public static FakeMeta start() {
        try {
            return new FakeMeta(HttpServer.create(new InetSocketAddress("localhost", 0), 0));
        } catch (IOException e) {
            throw new UncheckedIOException("Couldn't start the fake Meta Graph API", e);
        }
    }

    public String url() {
        return "http://localhost:" + server.getAddress().getPort();
    }

    public String addBusinessAccount() {
        String wabaId = randomId();
        numbersByWaba.put(wabaId, new CopyOnWriteArrayList<>());
        return wabaId;
    }

    public String addNumber(String wabaId) {
        String phoneNumberId = randomId();
        numbersByWaba.get(wabaId).add(phoneNumberId);
        return phoneNumberId;
    }

    List<String> subscribedWabas() {
        return subscribedWabas;
    }

    // The business account's templates from now on, each in Meta's JSON (see template(...))
    public void setTemplates(String wabaId, List<String> templates) {
        templatesByWaba.put(wabaId, List.copyOf(templates));
    }

    // From now on, Meta refuses the account's token when listing its templates, as it does once a token has expired
    public void expireTokenOf(String wabaId) {
        expiredTokenWabas.add(wabaId);
    }

    // One template as Meta's message_templates lists it: a header, a body with one variable, a footer and a button
    public static String template(String id, String name, String status, String rejectedReason, String body) {
        return """
                {"name":"%s","components":[{"type":"HEADER","format":"TEXT","text":"Hello"},{"type":"BODY","text":"%s","example":{"body_text":[["Robin"]]}},{"type":"FOOTER","text":"Reply STOP to opt out"},{"type":"BUTTONS","buttons":[{"type":"QUICK_REPLY","text":"On my way"}]}],"language":"en_US","status":"%s","category":"UTILITY","rejected_reason":"%s","id":"%s"}""".formatted(name, body, status, rejectedReason, id);
    }

    public List<SentText> sentTexts() {
        return sentTexts;
    }

    public List<SentInteractive> sentInteractives() {
        return sentInteractives;
    }

    public List<SentTemplate> sentTemplates() {
        return sentTemplates;
    }

    // The recipient of every send Meta got, accepted or not
    public List<String> sendAttempts() {
        return sendAttempts;
    }

    static String randomId() {
        return String.valueOf(ThreadLocalRandom.current().nextLong(100_000_000_000_000L, 999_999_999_999_999L));
    }

    // Paths look like /v27.0/{wabaId}/phone_numbers, /v27.0/{wabaId}/subscribed_apps or /v27.0/{phoneNumberId}/messages
    private void handle(HttpExchange exchange) throws IOException {
        String[] path = exchange.getRequestURI().getPath().split("/");
        String objectId = path[2];
        if (objectId.equals(BROKEN_WABA)) {
            respond(exchange, 503, error("Service temporarily unavailable"));
            return;
        }
        if (!("Bearer " + VALID_TOKEN).equals(exchange.getRequestHeaders().getFirst("Authorization"))) {
            respond(exchange, 401, error("Invalid OAuth access token - Cannot parse access token"), TOKEN_ERROR_CONTENT_TYPE);
            return;
        }
        if (path[3].equals("messages")) {
            sendMessage(exchange, objectId);
            return;
        }
        List<String> numbers = numbersByWaba.get(objectId);
        if (numbers == null) {
            respond(exchange, 400, unknownObject(objectId));
            return;
        }
        if (path[3].equals("subscribed_apps")) {
            subscribedWabas.add(objectId);
            respond(exchange, 200, "{\"success\":true}");
            return;
        }
        if (path[3].equals("message_templates")) {
            listTemplates(exchange, objectId);
            return;
        }
        respond(exchange, 200, phoneNumbers(numbers));
    }

    // The cursors are plain positions here; Meta's are opaque strings, which Hatch passes back as they are
    private void listTemplates(HttpExchange exchange, String wabaId) throws IOException {
        if (expiredTokenWabas.contains(wabaId)) {
            respond(exchange, 401, "{\"error\":{\"message\":\"Error validating access token: Session has expired.\",\"type\":\"OAuthException\",\"code\":190,\"error_subcode\":463,\"fbtrace_id\":\"AbCdEf\"}}", TOKEN_ERROR_CONTENT_TYPE);
            return;
        }
        List<String> templates = templatesByWaba.getOrDefault(wabaId, List.of());
        int from = Integer.parseInt(queryOf(exchange).getOrDefault("after", "0"));
        int to = Math.min(from + TEMPLATES_PER_PAGE, templates.size());
        String next = to < templates.size() ? ",\"next\":\"" + url() + "/next-page\"" : "";
        respond(exchange, 200, "{\"data\":[" + String.join(",", templates.subList(from, to)) + "],\"paging\":{\"cursors\":{\"before\":\"" + from + "\",\"after\":\"" + to + "\"}" + next + "}}");
    }

    private static Map<String, String> queryOf(HttpExchange exchange) {
        Map<String, String> query = new HashMap<>();
        String raw = exchange.getRequestURI().getQuery();
        if (raw == null) return query;
        for (String pair : raw.split("&")) {
            String[] parts = pair.split("=", 2);
            query.put(parts[0], parts.length > 1 ? parts[1] : "");
        }
        return query;
    }

    private void sendMessage(HttpExchange exchange, String phoneNumberId) throws IOException {
        if (!isKnownNumber(phoneNumberId)) {
            respond(exchange, 400, unknownObject(phoneNumberId));
            return;
        }
        OutgoingMessage message = JSON.readValue(exchange.getRequestBody().readAllBytes(), OutgoingMessage.class);
        sendAttempts.add(message.to());
        if (message.to().equals(NOT_ALLOWED_RECIPIENT)) {
            respond(exchange, 400, "{\"error\":{\"message\":\"(#131030) Recipient phone number not in allowed list\",\"type\":\"OAuthException\",\"code\":131030,\"error_data\":{\"messaging_product\":\"whatsapp\",\"details\":\"Recipient phone number not in allowed list: Add recipient phone number to recipient list and try again.\"},\"fbtrace_id\":\"AbCdEf\"}}");
            return;
        }
        if (message.to().equals(UNREACHABLE_RECIPIENT)) {
            respond(exchange, 503, error("Service temporarily unavailable"));
            return;
        }
        String wamid = "wamid.FAKE" + UUID.randomUUID();
        if (message.interactive() != null) sentInteractives.add(new SentInteractive(phoneNumberId, message.to(), message.interactive(), wamid));
        if (message.template() != null) sentTemplates.add(new SentTemplate(phoneNumberId, message.to(), message.template(), wamid));
        if (message.text() != null) sentTexts.add(new SentText(phoneNumberId, message.to(), message.text().body(), wamid));
        respond(exchange, 200, "{\"messaging_product\":\"whatsapp\",\"contacts\":[{\"input\":\"" + message.to() + "\",\"wa_id\":\"" + message.to() + "\"}],\"messages\":[{\"id\":\"" + wamid + "\"}]}");
    }

    private boolean isKnownNumber(String phoneNumberId) {
        for (List<String> numbers : numbersByWaba.values()) {
            if (numbers.contains(phoneNumberId)) return true;
        }
        return false;
    }

    private static String phoneNumbers(List<String> numbers) {
        StringJoiner data = new StringJoiner(",");
        for (String id : numbers) data.add("{\"verified_name\":\"" + VERIFIED_NAME + "\",\"display_phone_number\":\"" + DISPLAY_NUMBER + "\",\"id\":\"" + id + "\",\"quality_rating\":\"GREEN\"}");
        return "{\"data\":[" + data + "],\"paging\":{\"cursors\":{\"before\":\"QVFI\",\"after\":\"QVFI\"}}}";
    }

    private static String unknownObject(String objectId) {
        return error("Unsupported get request. Object with ID '" + objectId + "' does not exist");
    }

    private static String error(String message) {
        return "{\"error\":{\"message\":\"" + message + "\",\"type\":\"OAuthException\",\"code\":190,\"fbtrace_id\":\"AbCdEf\"}}";
    }

    private static void respond(HttpExchange exchange, int status, String json) throws IOException {
        respond(exchange, status, json, "application/json");
    }

    private static void respond(HttpExchange exchange, int status, String json, String contentType) throws IOException {
        byte[] body = json.getBytes(StandardCharsets.UTF_8);
        exchange.getResponseHeaders().set("Content-Type", contentType);
        exchange.sendResponseHeaders(status, body.length);
        try (OutputStream out = exchange.getResponseBody()) {
            out.write(body);
        }
    }

    @JsonIgnoreProperties(ignoreUnknown = true)
    private record OutgoingMessage(String to, Text text, JsonNode template, JsonNode interactive) {
    }

    @JsonIgnoreProperties(ignoreUnknown = true)
    private record Text(String body) {
    }
}
