package com.hatch.connector.webhook;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.hatch.connector.TestcontainersConfiguration;
import com.hatch.connector.messaging.MessagingConfig;
import com.hatch.events.MessageStatus;
import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.time.Instant;
import java.util.HexFormat;
import java.util.UUID;
import java.util.concurrent.ThreadLocalRandom;
import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.springframework.amqp.core.AmqpAdmin;
import org.springframework.amqp.core.BindingBuilder;
import org.springframework.amqp.core.Message;
import org.springframework.amqp.core.Queue;
import org.springframework.amqp.core.TopicExchange;
import org.springframework.amqp.rabbit.core.RabbitTemplate;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import tools.jackson.databind.json.JsonMapper;

// Meta's status webhooks for messages Hatch sent. Same properties as MetaWebhookTests, so they share one Spring context.
@SpringBootTest(properties = { "hatch.meta.app-secret=" + MetaWebhookTests.APP_SECRET, "hatch.meta.verify-token=" + MetaWebhookTests.VERIFY_TOKEN })
@AutoConfigureMockMvc
@Import(TestcontainersConfiguration.class)
@ExtendWith(OutputCaptureExtension.class)
class StatusUpdateTests {

    private static final long AT_SECONDS = 1796160000;
    private static final String WINDOW_CLOSED = "Message failed to send because more than 24 hours have passed since the customer last replied to this number.";

    private final MockMvc mockMvc;
    private final JdbcTemplate jdbc;
    private final AmqpAdmin rabbitAdmin;
    private final RabbitTemplate rabbit;
    private final JsonMapper jsonMapper;

    StatusUpdateTests(@Autowired MockMvc mockMvc, @Autowired JdbcTemplate jdbc, @Autowired AmqpAdmin rabbitAdmin, @Autowired RabbitTemplate rabbit, @Autowired JsonMapper jsonMapper) {
        this.mockMvc = mockMvc;
        this.jdbc = jdbc;
        this.rabbitAdmin = rabbitAdmin;
        this.rabbit = rabbit;
        this.jsonMapper = jsonMapper;
    }

    @Test
    void publishesTheStatusOfAMessageHatchSent() throws Exception {
        Queue published = listenForStatuses();
        UUID ours = UUID.randomUUID();
        String phoneNumberId = connectedNumber(ours);
        String wamid = newWamid();
        UUID messageId = sentMessage(ours, wamid);
        deliver(statusWebhook(phoneNumberId, wamid, "delivered")).andExpect(status().isOk());
        MessageStatus event = nextEvent(published, 5000);
        assertThat(event.workspaceId()).isEqualTo(ours);
        assertThat(event.messageId()).isEqualTo(messageId);
        assertThat(event.wamid()).isEqualTo(wamid);
        assertThat(event.status()).isEqualTo(MessageStatus.Status.DELIVERED);
        assertThat(event.at()).isEqualTo(Instant.ofEpochSecond(AT_SECONDS));
        assertThat(event.reason()).isNull();
    }

    @Test
    void explainsWhyAMessageFailedInMetasWords() throws Exception {
        Queue published = listenForStatuses();
        UUID ours = UUID.randomUUID();
        String phoneNumberId = connectedNumber(ours);
        String wamid = newWamid();
        sentMessage(ours, wamid);
        deliver(failedWebhook(phoneNumberId, wamid)).andExpect(status().isOk());
        MessageStatus event = nextEvent(published, 5000);
        assertThat(event.status()).isEqualTo(MessageStatus.Status.FAILED);
        assertThat(event.reason()).isEqualTo(WINDOW_CLOSED);
    }

    @Test
    void dropsAStatusOfAMessageHatchDidNotSend(CapturedOutput output) throws Exception {
        Queue published = listenForStatuses();
        String wamid = newWamid();
        deliver(statusWebhook(connectedNumber(UUID.randomUUID()), wamid, "read")).andExpect(status().isOk());
        assertThat(nextEvent(published, 1000)).isNull();
        assertThat(output).contains("Dropped status read of " + wamid + ": Hatch didn't send a message with that wamid");
    }

    @Test
    void neverReportsAStatusToAnotherWorkspacesMessage() throws Exception {
        Queue published = listenForStatuses();
        String wamid = newWamid();
        sentMessage(UUID.randomUUID(), wamid);
        deliver(statusWebhook(connectedNumber(UUID.randomUUID()), wamid, "read")).andExpect(status().isOk());
        assertThat(nextEvent(published, 1000)).isNull();
    }

    // Exclusive but not auto-delete: receiving with a timeout subscribes and unsubscribes, and an auto-delete queue would
    // disappear after the first message
    private Queue listenForStatuses() {
        Queue queue = new Queue("test.message.status." + UUID.randomUUID(), false, true, false);
        rabbitAdmin.declareQueue(queue);
        rabbitAdmin.declareBinding(BindingBuilder.bind(queue).to(new TopicExchange(MessagingConfig.EVENTS_EXCHANGE)).with(MessageStatus.ROUTING_KEY));
        return queue;
    }

    private MessageStatus nextEvent(Queue queue, long timeoutMillis) {
        Message message = rabbit.receive(queue.getName(), timeoutMillis);
        if (message == null) return null;
        return jsonMapper.readValue(message.getBody(), MessageStatus.class);
    }

    // Straight into the tables: connecting and sending through the API need a fake Meta, and other tests cover that
    private String connectedNumber(UUID workspaceId) {
        String phoneNumberId = randomId();
        jdbc.update("INSERT INTO whatsapp_accounts (id, workspace_id, phone_number_id, waba_id, display_number, verified_name, access_token_encrypted, connected_at) VALUES (?, ?, ?, '1', '+1 555-000-1111', 'Test Shop', 'not-a-token', now())", UUID.randomUUID(), workspaceId, phoneNumberId);
        return phoneNumberId;
    }

    private UUID sentMessage(UUID workspaceId, String wamid) {
        UUID messageId = UUID.randomUUID();
        jdbc.update("INSERT INTO sent_messages (message_id, workspace_id, wamid, sent_at) VALUES (?, ?, ?, now())", messageId, workspaceId, wamid);
        return messageId;
    }

    private ResultActions deliver(String body) throws Exception {
        return mockMvc.perform(post("/webhooks/meta").contentType(MediaType.APPLICATION_JSON).header("X-Hub-Signature-256", signatureOf(body)).content(body));
    }

    // With the conversation and pricing fields Meta adds, which Hatch ignores
    private static String statusWebhook(String phoneNumberId, String wamid, String status) {
        return """
                {"object":"whatsapp_business_account","entry":[{"id":"100000000000001","changes":[{"field":"messages","value":{"messaging_product":"whatsapp","metadata":{"display_phone_number":"15550001111","phone_number_id":"%s"},"statuses":[{"id":"%s","status":"%s","timestamp":"%d","recipient_id":"15550002222","conversation":{"id":"c1","origin":{"type":"service"}},"pricing":{"billable":true,"pricing_model":"PMP","category":"service"}}]}}]}]}""".formatted(phoneNumberId, wamid, status, AT_SECONDS);
    }

    private static String failedWebhook(String phoneNumberId, String wamid) {
        return """
                {"object":"whatsapp_business_account","entry":[{"id":"100000000000001","changes":[{"field":"messages","value":{"messaging_product":"whatsapp","metadata":{"display_phone_number":"15550001111","phone_number_id":"%s"},"statuses":[{"id":"%s","status":"failed","timestamp":"%d","recipient_id":"15550002222","errors":[{"code":131047,"title":"Re-engagement message","message":"Re-engagement message","error_data":{"details":"%s"},"href":"https://developers.facebook.com/docs/whatsapp/cloud-api/support/error-codes/"}]}]}}]}]}""".formatted(phoneNumberId, wamid, AT_SECONDS, WINDOW_CLOSED);
    }

    private static String newWamid() {
        return "wamid.TEST" + UUID.randomUUID();
    }

    private static String randomId() {
        return String.valueOf(ThreadLocalRandom.current().nextLong(100_000_000_000_000L, 1_000_000_000_000_000L));
    }

    private static String signatureOf(String body) throws GeneralSecurityException {
        Mac mac = Mac.getInstance("HmacSHA256");
        mac.init(new SecretKeySpec(MetaWebhookTests.APP_SECRET.getBytes(StandardCharsets.UTF_8), "HmacSHA256"));
        return "sha256=" + HexFormat.of().formatHex(mac.doFinal(body.getBytes(StandardCharsets.UTF_8)));
    }
}
