package com.hatch.connector.webhook;

import static org.assertj.core.api.Assertions.assertThat;

import com.hatch.connector.TestcontainersConfiguration;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.context.annotation.Import;

// A real server on purpose: MockMvc skips the error dispatch, which is where a missing secret used to turn into a 401
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT, properties = "hatch.meta.app-secret=")
@Import(TestcontainersConfiguration.class)
class MetaWebhookWithoutAppSecretTests {

    private final int port;

    MetaWebhookWithoutAppSecretTests(@LocalServerPort int port) {
        this.port = port;
    }

    @Test
    void answersWithAServerErrorWhenTheAppSecretIsMissing() throws Exception {
        HttpRequest.Builder request = HttpRequest.newBuilder(URI.create("http://localhost:" + port + "/webhooks/meta"));
        request.header("Content-Type", "application/json").header("X-Hub-Signature-256", "sha256=00");
        request.POST(HttpRequest.BodyPublishers.ofString("{}"));
        HttpResponse<String> response = HttpClient.newHttpClient().send(request.build(), HttpResponse.BodyHandlers.ofString());
        assertThat(response.statusCode()).isEqualTo(500);
    }
}
