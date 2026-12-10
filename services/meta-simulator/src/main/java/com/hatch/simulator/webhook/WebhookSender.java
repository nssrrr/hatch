package com.hatch.simulator.webhook;

import com.hatch.simulator.SimulatorProperties;
import com.hatch.simulator.business.Business;
import com.hatch.simulator.business.Businesses;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpRequest;
import org.springframework.http.MediaType;
import org.springframework.http.client.SimpleClientHttpRequestFactory;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;
import tools.jackson.databind.json.JsonMapper;

// Sends webhooks to Hatch the way Meta does: only for business accounts that subscribed an app, as JSON, with
// X-Hub-Signature-256 over the exact bytes sent. Every attempt goes in the delivery log, including the ones that fail.
@Component
public class WebhookSender {

    private static final Logger log = LoggerFactory.getLogger(WebhookSender.class);
    private static final String SIGNATURE_HEADER = "X-Hub-Signature-256";
    private static final String META_USER_AGENT = "facebookexternalua";

    private final SimulatorProperties simulator;
    private final Businesses businesses;
    private final WebhookSignature signature;
    private final DeliveryLog deliveries;
    private final JsonMapper json;
    private final RestClient http;

    WebhookSender(SimulatorProperties simulator, Businesses businesses, WebhookSignature signature, DeliveryLog deliveries, JsonMapper json) {
        this.simulator = simulator;
        this.businesses = businesses;
        this.signature = signature;
        this.deliveries = deliveries;
        this.json = json;
        SimpleClientHttpRequestFactory requests = new SimpleClientHttpRequestFactory();
        requests.setConnectTimeout(Duration.ofSeconds(5));
        requests.setReadTimeout(Duration.ofSeconds(10));
        this.http = RestClient.builder().requestFactory(requests).build();
    }

    public Delivery deliver(Business business, String subject, WebhookPayload payload) {
        byte[] body = json.writeValueAsBytes(payload);
        if (!businesses.isSubscribed(business)) return deliveries.add(Delivery.notSubscribed(business, subject, body));
        String signed = signature.of(body);
        return deliveries.add(post(business, subject, body, signed));
    }

    private Delivery post(Business business, String subject, byte[] body, String signed) {
        RestClient.RequestBodySpec request = http.post().uri(simulator.webhookUrl());
        request.contentType(MediaType.APPLICATION_JSON);
        request.header(SIGNATURE_HEADER, signed);
        request.header(HttpHeaders.USER_AGENT, META_USER_AGENT);
        request.body(body);
        try {
            Answer answer = request.exchange(WebhookSender::answerOf);
            return Delivery.answered(business, subject, body, answer.status(), answer.body());
        } catch (RestClientException failed) {
            log.warn("Couldn't deliver the webhook about {} to {}", subject, simulator.webhookUrl(), failed);
            return Delivery.unreachable(business, subject, body, simulator.webhookUrl(), failed.getMessage());
        }
    }

    // Any answer counts, 4xx and 5xx included: the log shows what Hatch said
    private static Answer answerOf(HttpRequest request, RestClient.RequestHeadersSpec.ConvertibleClientHttpResponse response) throws IOException {
        String body = new String(response.getBody().readAllBytes(), StandardCharsets.UTF_8);
        return new Answer(response.getStatusCode().value(), body);
    }

    private record Answer(int status, String body) {
    }
}
