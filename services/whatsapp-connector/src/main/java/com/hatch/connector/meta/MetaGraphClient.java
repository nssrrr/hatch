package com.hatch.connector.meta;

import com.fasterxml.jackson.annotation.JsonProperty;
import java.net.URI;
import java.net.http.HttpClient;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.client.JdkClientHttpRequestFactory;
import org.springframework.http.converter.json.JacksonJsonHttpMessageConverter;
import org.springframework.stereotype.Component;
import org.springframework.web.client.HttpClientErrorException;
import org.springframework.web.client.RestClient;
import org.springframework.web.util.UriBuilder;
import tools.jackson.databind.json.JsonMapper;

// Hatch's calls to Meta's Graph API. Every call uses the workspace's own access token. A 4xx means Meta refused the
// customer's details (MetaRejectedException); a 5xx or a network failure stays a RestClientException: Meta is unreachable.
@Component
public class MetaGraphClient {

    // Meta answers in well under a second. Without limits, a call that hangs would hold a listener thread for good.
    private static final Duration CONNECT_TIMEOUT = Duration.ofSeconds(5);
    private static final Duration READ_TIMEOUT = Duration.ofSeconds(10);

    private static final String TEMPLATE_FIELDS = "id,name,language,status,category,components,rejected_reason";
    private static final int TEMPLATES_PER_PAGE = 100;

    // Meta labels some errors, an invalid or expired token among them, text/javascript, though the body is JSON. Without it
    // here, Meta's reason can't be read, and a refusal looks like Meta being unreachable (004, Bugs fixed).
    private static final List<MediaType> META_JSON_TYPES = List.of(MediaType.APPLICATION_JSON, new MediaType("application", "*+json"), new MediaType("text", "javascript"));

    private final RestClient graph;

    MetaGraphClient(MetaProperties meta, JsonMapper jsonMapper) {
        RestClient.Builder builder = RestClient.builder().baseUrl(meta.graphUrl() + "/" + meta.graphApiVersion()).requestFactory(withTimeouts());
        JacksonJsonHttpMessageConverter json = new JacksonJsonHttpMessageConverter(jsonMapper);
        json.setSupportedMediaTypes(META_JSON_TYPES);
        builder.configureMessageConverters((converters) -> converters.withJsonConverter(json));
        this.graph = builder.build();
    }

    // The JDK's HttpClient, as RestClient picks by default, with timeouts added
    private static JdkClientHttpRequestFactory withTimeouts() {
        JdkClientHttpRequestFactory requests = new JdkClientHttpRequestFactory(HttpClient.newBuilder().connectTimeout(CONNECT_TIMEOUT).build());
        requests.setReadTimeout(READ_TIMEOUT);
        return requests;
    }

    // Looking the number up in the business account's own list proves all three details belong together: the token can
    // read the account, and the number is in it. A number from another account would connect but never get its webhooks.
    public MetaPhoneNumber findPhoneNumber(String wabaId, String phoneNumberId, String accessToken) {
        RestClient.RequestHeadersSpec<?> request = graph.get().uri("/{wabaId}/phone_numbers?fields=id,display_phone_number,verified_name", wabaId);
        PhoneNumbers numbers = send(request, accessToken, PhoneNumbers.class);
        for (MetaPhoneNumber number : numbers.data()) {
            if (number.id().equals(phoneNumberId)) return number;
        }
        throw new MetaRejectedException("Phone number ID " + phoneNumberId + " isn't in WhatsApp Business Account " + wabaId);
    }

    // Without this, Meta never sends the account's messages to Hatch's webhook, and nothing says so (see the gotchas)
    public void subscribeToWebhooks(String wabaId, String accessToken) {
        RestClient.RequestHeadersSpec<?> request = graph.post().uri("/{wabaId}/subscribed_apps", wabaId);
        Success result = send(request, accessToken, Success.class);
        if (!result.success()) throw new MetaRejectedException("Meta didn't subscribe Hatch to WhatsApp Business Account " + wabaId);
    }

    // Each send returns Meta's ID for the message (wamid), which its status webhooks refer to
    public String sendText(String phoneNumberId, String to, String text, String accessToken) {
        return postMessage(phoneNumberId, new TextMessage("whatsapp", "individual", to, "text", new Text(text)), accessToken);
    }

    public String sendTemplate(String phoneNumberId, String to, MetaTemplateMessage template, String accessToken) {
        return postMessage(phoneNumberId, new TemplateSend("whatsapp", "individual", to, "template", template), accessToken);
    }

    public String sendInteractive(String phoneNumberId, String to, MetaInteractiveMessage interactive, String accessToken) {
        return postMessage(phoneNumberId, new InteractiveSend("whatsapp", "individual", to, "interactive", interactive), accessToken);
    }

    private String postMessage(String phoneNumberId, Object message, String accessToken) {
        RestClient.RequestBodySpec request = graph.post().uri("/{phoneNumberId}/messages", phoneNumberId);
        AcceptedMessages accepted = send(request.body(message), accessToken, AcceptedMessages.class);
        return accepted.messages().getFirst().id();
    }

    // Every template of the business account, whatever its status, following Meta's paging. Meta can answer fewer than
    // the limit on any page, so the only sign of the last one is that paging.next is missing.
    public List<MetaTemplate> listTemplates(String wabaId, String accessToken) {
        List<MetaTemplate> templates = new ArrayList<>();
        String after = null;
        do {
            TemplatePage page = templatesPage(wabaId, after, accessToken);
            templates.addAll(page.data());
            after = page.nextCursor();
        } while (after != null);
        return templates;
    }

    private TemplatePage templatesPage(String wabaId, String after, String accessToken) {
        return send(graph.get().uri((uri) -> templatesPage(uri, wabaId, after)), accessToken, TemplatePage.class);
    }

    private static URI templatesPage(UriBuilder uri, String wabaId, String after) {
        uri.path("/{wabaId}/message_templates").queryParam("fields", TEMPLATE_FIELDS).queryParam("limit", TEMPLATES_PER_PAGE);
        if (after != null) uri.queryParam("after", after);
        return uri.build(wabaId);
    }

    private static <T> T send(RestClient.RequestHeadersSpec<?> request, String accessToken, Class<T> responseType) {
        request.header(HttpHeaders.AUTHORIZATION, "Bearer " + accessToken);
        try {
            return request.retrieve().body(responseType);
        } catch (HttpClientErrorException rejected) {
            throw new MetaRejectedException(explanationOf(rejected));
        }
    }

    private static String explanationOf(HttpClientErrorException rejected) {
        ErrorResponse response = rejected.getResponseBodyAs(ErrorResponse.class);
        if (response == null || response.error() == null) return "Meta answered " + rejected.getStatusCode();
        return response.error().message();
    }

    private record PhoneNumbers(List<MetaPhoneNumber> data) {
    }

    private record Success(boolean success) {
    }

    private record TextMessage(@JsonProperty("messaging_product") String messagingProduct, @JsonProperty("recipient_type") String recipientType, String to, String type, Text text) {
    }

    private record Text(String body) {
    }

    private record TemplateSend(@JsonProperty("messaging_product") String messagingProduct, @JsonProperty("recipient_type") String recipientType, String to, String type, MetaTemplateMessage template) {
    }

    private record InteractiveSend(@JsonProperty("messaging_product") String messagingProduct, @JsonProperty("recipient_type") String recipientType, String to, String type, MetaInteractiveMessage interactive) {
    }

    private record AcceptedMessages(List<AcceptedMessage> messages) {
    }

    private record AcceptedMessage(String id) {
    }

    private record TemplatePage(List<MetaTemplate> data, Paging paging) {

        TemplatePage {
            data = data == null ? List.of() : data;
        }

        String nextCursor() {
            if (paging == null || paging.next() == null) return null;
            return paging.cursors().after();
        }
    }

    private record Paging(Cursors cursors, String next) {
    }

    private record Cursors(String before, String after) {
    }

    private record ErrorResponse(MetaError error) {
    }

    private record MetaError(String message) {
    }
}
