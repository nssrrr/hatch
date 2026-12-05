package com.hatch.gateway;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.security.test.web.reactive.server.SecurityMockServerConfigurers.springSecurity;

import java.net.URI;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.ApplicationContext;
import org.springframework.http.HttpMethod;
import org.springframework.http.ResponseCookie;
import org.springframework.test.web.reactive.server.EntityExchangeResult;
import org.springframework.test.web.reactive.server.WebTestClient;

@SpringBootTest
class LoginTests {

    private final ApplicationContext context;
    private WebTestClient client;

    LoginTests(@Autowired ApplicationContext context) {
        this.context = context;
    }

    @BeforeEach
    void setUp() {
        client = WebTestClient.bindToApplicationContext(context).apply(springSecurity()).configureClient().build();
    }

    @Test
    void answersApiCallsWithoutSessionWith401() {
        assertThat(send(HttpMethod.GET, "/api/me").getStatus().value()).isEqualTo(401);
    }

    @Test
    void keepsStatusChecksPublic() {
        assertThat(send(HttpMethod.GET, "/api/status/gateway").getStatus().value()).isEqualTo(200);
    }

    @Test
    void sendsLoginToKeycloakWithPkceAndOurCallback() {
        EntityExchangeResult<byte[]> result = send(HttpMethod.GET, "/api/auth/login/keycloak");
        URI location = result.getResponseHeaders().getLocation();
        assertThat(result.getStatus().value()).isEqualTo(302);
        assertThat(location.toString()).startsWith("http://localhost:8180/realms/hatch/protocol/openid-connect/auth?");
        assertThat(location.getQuery()).contains("client_id=hatch-gateway", "code_challenge_method=S256", "/api/auth/callback/keycloak");
    }

    @Test
    void refusesLogoutWithoutCsrfToken() {
        assertThat(send(HttpMethod.POST, "/api/auth/logout").getStatus().value()).isEqualTo(403);
    }

    // Meta has no session and no CSRF token. Nothing runs behind the gateway in this test, so getting past security
    // means the gateway tried to forward it, and the connector checks Meta's signature.
    @Test
    void letsMetaWebhooksThroughWithoutLoginOrCsrf() {
        assertThat(send(HttpMethod.POST, "/webhooks/meta").getStatus().value()).isNotIn(401, 403);
    }

    @Test
    void givesTheBrowserACsrfCookie() {
        ResponseCookie cookie = send(HttpMethod.GET, "/api/status/gateway").getResponseCookies().getFirst("XSRF-TOKEN");
        assertThat(cookie).isNotNull();
        assertThat(cookie.getValue()).isNotBlank();
    }

    private EntityExchangeResult<byte[]> send(HttpMethod method, String path) {
        WebTestClient.RequestBodySpec request = client.method(method).uri(path);
        WebTestClient.ResponseSpec response = request.exchange();
        return response.expectBody().returnResult();
    }
}
