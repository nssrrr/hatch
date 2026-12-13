package com.hatch.inbox.live;

import static org.assertj.core.api.Assertions.assertThat;

import com.hatch.events.MessageReceived;
import com.hatch.inbox.TestcontainersConfiguration;
import com.hatch.inbox.messaging.MessagingConfig;
import com.hatch.inbox.tenancy.WorkspaceTenantResolver;
import java.net.URI;
import java.time.Duration;
import java.time.Instant;
import java.util.UUID;
import java.util.concurrent.BlockingQueue;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.Test;
import org.springframework.amqp.rabbit.core.RabbitTemplate;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.web.socket.CloseStatus;
import org.springframework.web.socket.TextMessage;
import org.springframework.web.socket.WebSocketHttpHeaders;
import org.springframework.web.socket.WebSocketSession;
import org.springframework.web.socket.client.standard.StandardWebSocketClient;
import org.springframework.web.socket.handler.TextWebSocketHandler;

// Real sockets against a running inbox-service, with X-Workspace-Id as the gateway sends it. Messages go in through
// RabbitMQ, the way the connector sends them. Checking the user belongs to the workspace is the gateway's job.
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@Import(TestcontainersConfiguration.class)
class InboxSocketsTests {

    private static final String PHONE_NUMBER_ID = "109876543210001";
    private static final Duration PATIENCE = Duration.ofSeconds(10);

    private final int port;
    private final RabbitTemplate rabbit;
    private final JdbcTemplate jdbc;

    InboxSocketsTests(@LocalServerPort int port, @Autowired RabbitTemplate rabbit, @Autowired JdbcTemplate jdbc) {
        this.port = port;
        this.rabbit = rabbit;
        this.jdbc = jdbc;
    }

    @Test
    void tellsTheWorkspaceWhichConversationGotAMessage() throws Exception {
        UUID ours = UUID.randomUUID();
        Browser browser = connect(ours);
        String waId = newWaId();
        receive(ours, waId);
        assertThat(browser.nextPush(PATIENCE)).isEqualTo("{\"conversationId\":\"" + conversationOf(ours, waId) + "\"}");
    }

    @Test
    void neverTellsAnotherWorkspace() throws Exception {
        Browser ours = connect(UUID.randomUUID());
        UUID theirWorkspace = UUID.randomUUID();
        Browser theirs = connect(theirWorkspace);
        receive(theirWorkspace, newWaId());
        assertThat(theirs.nextPush(PATIENCE)).isNotNull();
        assertThat(ours.nextPush(Duration.ofMillis(500))).isNull();
    }

    @Test
    void closesASocketThatNamesNoWorkspace() throws Exception {
        Browser browser = open(signedIn());
        assertThat(browser.closing(PATIENCE).getCode()).isEqualTo(CloseStatus.POLICY_VIOLATION.getCode());
    }

    private Browser connect(UUID workspaceId) throws Exception {
        WebSocketHttpHeaders headers = signedIn();
        headers.add(WorkspaceTenantResolver.WORKSPACE_HEADER, workspaceId.toString());
        return open(headers);
    }

    private Browser open(WebSocketHttpHeaders headers) throws Exception {
        Browser browser = new Browser();
        new StandardWebSocketClient().execute(browser, headers, URI.create("ws://localhost:" + port + "/ws/inbox")).get(PATIENCE.toSeconds(), TimeUnit.SECONDS);
        return browser;
    }

    private void receive(UUID workspaceId, String waId) {
        MessageReceived event = new MessageReceived(UUID.randomUUID(), workspaceId, Instant.now(), "wamid.TEST" + UUID.randomUUID(), PHONE_NUMBER_ID, waId, "Sam", "text", "Is it still on sale?", Instant.now(), null);
        rabbit.convertAndSend(MessagingConfig.EVENTS_EXCHANGE, MessageReceived.ROUTING_KEY, event);
    }

    private UUID conversationOf(UUID workspaceId, String waId) {
        return jdbc.queryForObject("SELECT v.id FROM conversations v JOIN contacts c ON c.id = v.contact_id WHERE c.workspace_id = ? AND c.wa_id = ?", UUID.class, workspaceId, waId);
    }

    // Any token will do: AnyTokenIsValid stands in for Keycloak
    private static WebSocketHttpHeaders signedIn() {
        WebSocketHttpHeaders headers = new WebSocketHttpHeaders();
        headers.setBearerAuth("any-token");
        return headers;
    }

    private static String newWaId() {
        return String.valueOf(15550000000L + (long) (Math.random() * 9_999_999));
    }

    // The browser's end of a socket: what was pushed to it, and how it was closed
    private static final class Browser extends TextWebSocketHandler {

        private final BlockingQueue<String> pushes = new LinkedBlockingQueue<>();
        private final BlockingQueue<CloseStatus> closes = new LinkedBlockingQueue<>();

        @Override
        protected void handleTextMessage(WebSocketSession socket, TextMessage message) {
            pushes.add(message.getPayload());
        }

        @Override
        public void afterConnectionClosed(WebSocketSession socket, CloseStatus status) {
            closes.add(status);
        }

        String nextPush(Duration within) throws InterruptedException {
            return pushes.poll(within.toMillis(), TimeUnit.MILLISECONDS);
        }

        CloseStatus closing(Duration within) throws InterruptedException {
            return closes.poll(within.toMillis(), TimeUnit.MILLISECONDS);
        }
    }

    @TestConfiguration(proxyBeanMethods = false)
    static class AnyTokenIsValid {

        @Bean
        JwtDecoder jwtDecoder() {
            return (token) -> Jwt.withTokenValue(token).header("alg", "none").subject("agent").build();
        }
    }
}
