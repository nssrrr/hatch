package com.hatch.gateway;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.security.test.web.reactive.server.SecurityMockServerConfigurers.mockAuthentication;
import static org.springframework.security.test.web.reactive.server.SecurityMockServerConfigurers.springSecurity;

import com.hatch.gateway.security.KeycloakClientConfig;
import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.concurrent.atomic.AtomicInteger;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.ApplicationContext;
import org.springframework.security.oauth2.client.OAuth2AuthorizedClient;
import org.springframework.security.oauth2.client.ReactiveOAuth2AuthorizedClientService;
import org.springframework.security.oauth2.client.authentication.OAuth2AuthenticationToken;
import org.springframework.security.oauth2.client.registration.ClientRegistration;
import org.springframework.security.oauth2.client.registration.ReactiveClientRegistrationRepository;
import org.springframework.security.oauth2.core.OAuth2AccessToken;
import org.springframework.security.oauth2.core.OAuth2RefreshToken;
import org.springframework.security.oauth2.core.user.DefaultOAuth2User;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.web.reactive.server.WebTestClient;

// The gateway's session can outlive Keycloak's. Then refreshing the user's token fails, and the browser must hear
// "signed out" (401), which sends it to sign in, not an error that makes the app show the status page.
@SpringBootTest
class EndedLoginTests {

    private static final AtomicInteger refreshes = new AtomicInteger();
    private static final HttpServer keycloak = keycloakWhoseSessionHasExpired();

    private final ApplicationContext context;
    private final ReactiveOAuth2AuthorizedClientService authorizedClients;
    private final ReactiveClientRegistrationRepository registrations;
    private WebTestClient client;

    EndedLoginTests(@Autowired ApplicationContext context, @Autowired ReactiveOAuth2AuthorizedClientService authorizedClients, @Autowired ReactiveClientRegistrationRepository registrations) {
        this.context = context;
        this.authorizedClients = authorizedClients;
        this.registrations = registrations;
    }

    @DynamicPropertySource
    static void keycloakUrl(DynamicPropertyRegistry registry) {
        registry.add("hatch.keycloak.internal-url", () -> "http://localhost:" + keycloak.getAddress().getPort());
    }

    @AfterAll
    static void stopKeycloak() {
        keycloak.stop(0);
    }

    @BeforeEach
    void setUp() {
        client = WebTestClient.bindToApplicationContext(context).apply(springSecurity()).configureClient().build();
        refreshes.set(0);
    }

    @Test
    void answers401WhenKeycloakRefusesToRefreshTheToken() {
        OAuth2AuthenticationToken ahmad = signedIn("ahmad");
        authorizedClients.saveAuthorizedClient(expiredTokensOf("ahmad"), ahmad).block();
        assertThat(statusOfApiMe(ahmad)).isEqualTo(401);
        assertThat(refreshes).hasValue(1);
    }

    @Test
    void answers401WhenTheSessionHasNoTokensLeft() {
        assertThat(statusOfApiMe(signedIn("robin"))).isEqualTo(401);
    }

    private int statusOfApiMe(OAuth2AuthenticationToken user) {
        WebTestClient signedInClient = client.mutateWith(mockAuthentication(user));
        WebTestClient.ResponseSpec response = signedInClient.get().uri("/api/me").exchange();
        return response.expectBody().returnResult().getStatus().value();
    }

    private static OAuth2AuthenticationToken signedIn(String userName) {
        DefaultOAuth2User user = new DefaultOAuth2User(List.of(), Map.of("preferred_username", userName), "preferred_username");
        return new OAuth2AuthenticationToken(user, List.of(), KeycloakClientConfig.REGISTRATION_ID);
    }

    private OAuth2AuthorizedClient expiredTokensOf(String userName) {
        ClientRegistration registration = registrations.findByRegistrationId(KeycloakClientConfig.REGISTRATION_ID).block();
        Instant anHourAgo = Instant.now().minusSeconds(3600);
        OAuth2AccessToken accessToken = new OAuth2AccessToken(OAuth2AccessToken.TokenType.BEARER, "expired-access", anHourAgo, anHourAgo.plusSeconds(300));
        return new OAuth2AuthorizedClient(registration, userName, accessToken, new OAuth2RefreshToken("expired-refresh", anHourAgo));
    }

    // Answers every call the way Keycloak answers a refresh after its session has expired
    private static HttpServer keycloakWhoseSessionHasExpired() {
        try {
            HttpServer server = HttpServer.create(new InetSocketAddress("localhost", 0), 0);
            server.createContext("/", EndedLoginTests::refuse);
            server.start();
            return server;
        } catch (IOException failure) {
            throw new UncheckedIOException("Couldn't start the stand-in Keycloak", failure);
        }
    }

    private static void refuse(HttpExchange exchange) throws IOException {
        refreshes.incrementAndGet();
        byte[] body = "{\"error\":\"invalid_grant\",\"error_description\":\"Token is not active\"}".getBytes(StandardCharsets.UTF_8);
        exchange.getResponseHeaders().set("Content-Type", "application/json");
        exchange.sendResponseHeaders(400, body.length);
        exchange.getResponseBody().write(body);
        exchange.close();
    }
}
