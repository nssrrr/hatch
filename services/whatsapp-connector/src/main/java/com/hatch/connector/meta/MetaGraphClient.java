package com.hatch.connector.meta;

import java.util.List;
import org.springframework.http.HttpHeaders;
import org.springframework.http.converter.json.JacksonJsonHttpMessageConverter;
import org.springframework.stereotype.Component;
import org.springframework.web.client.HttpClientErrorException;
import org.springframework.web.client.RestClient;
import tools.jackson.databind.json.JsonMapper;

// Hatch's calls to Meta's Graph API. Every call uses the workspace's own access token. A 4xx means Meta refused the
// customer's details (MetaRejectedException); a 5xx or a network failure stays a RestClientException: Meta is unreachable.
@Component
public class MetaGraphClient {

    private final RestClient graph;

    MetaGraphClient(MetaProperties meta, JsonMapper jsonMapper) {
        RestClient.Builder builder = RestClient.builder().baseUrl(meta.graphUrl() + "/" + meta.graphApiVersion());
        builder.configureMessageConverters((converters) -> converters.withJsonConverter(new JacksonJsonHttpMessageConverter(jsonMapper)));
        this.graph = builder.build();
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

    private record ErrorResponse(Error error) {
    }

    private record Error(String message) {
    }
}
