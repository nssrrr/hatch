package com.hatch.connector.webhook;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.hatch.connector.TestcontainersConfiguration;
import com.hatch.connector.messaging.MessagingConfig;
import com.hatch.events.MessageReceived;
import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.sql.Timestamp;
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

// Same properties as MetaWebhookTests, so both share one Spring context
@SpringBootTest(properties = { "hatch.meta.app-secret=" + MetaWebhookTests.APP_SECRET, "hatch.meta.verify-token=" + MetaWebhookTests.VERIFY_TOKEN })
@AutoConfigureMockMvc
@Import(TestcontainersConfiguration.class)
@ExtendWith(OutputCaptureExtension.class)
class IncomingMessageTests {

    private static final String CUSTOMER_WA_ID = "15550002222";
    private static final long SENT_AT_SECONDS = 1796160000;

    private final MockMvc mockMvc;
    private final JdbcTemplate jdbc;
    private final AmqpAdmin rabbitAdmin;
    private final RabbitTemplate rabbit;
    private final JsonMapper jsonMapper;

    IncomingMessageTests(@Autowired MockMvc mockMvc, @Autowired JdbcTemplate jdbc, @Autowired AmqpAdmin rabbitAdmin, @Autowired RabbitTemplate rabbit, @Autowired JsonMapper jsonMapper) {
        this.mockMvc = mockMvc;
        this.jdbc = jdbc;
        this.rabbitAdmin = rabbitAdmin;
        this.rabbit = rabbit;
        this.jsonMapper = jsonMapper;
    }

    @Test
    void publishesTheMessageForTheWorkspaceThatOwnsTheNumber() throws Exception {
        Queue published = listenForReceivedMessages();
        UUID ours = UUID.randomUUID();
        String phoneNumberId = connectedNumber(ours);
        String wamid = newWamid();
        deliver(textMessage(phoneNumberId, wamid)).andExpect(status().isOk());
        MessageReceived event = nextEvent(published, 5000);
        assertThat(event.workspaceId()).isEqualTo(ours);
        assertThat(event.wamid()).isEqualTo(wamid);
        assertThat(event.phoneNumberId()).isEqualTo(phoneNumberId);
        assertThat(event.contactWaId()).isEqualTo(CUSTOMER_WA_ID);
        assertThat(event.contactName()).isEqualTo("Sam");
        assertThat(event.type()).isEqualTo("text");
        assertThat(event.text()).isEqualTo("Do you have this in green?");
        assertThat(event.sentAt()).isEqualTo(Instant.ofEpochSecond(SENT_AT_SECONDS));
    }

    @Test
    void passesOnATappedQuickReplyWithItsButtonsText() throws Exception {
        Queue published = listenForReceivedMessages();
        String phoneNumberId = connectedNumber(UUID.randomUUID());
        deliver(quickReply(phoneNumberId, newWamid())).andExpect(status().isOk());
        MessageReceived event = nextEvent(published, 5000);
        assertThat(event.type()).isEqualTo("button");
        assertThat(event.text()).isEqualTo("On my way");
        assertThat(event.choiceId()).isEqualTo("On my way");
        assertThat(lastIncomingAt(phoneNumberId)).isEqualTo(Instant.ofEpochSecond(SENT_AT_SECONDS));
    }

    @Test
    void passesOnATappedReplyButtonWithItsTitleAndID() throws Exception {
        Queue published = listenForReceivedMessages();
        deliver(buttonReply(connectedNumber(UUID.randomUUID()), newWamid())).andExpect(status().isOk());
        MessageReceived event = nextEvent(published, 5000);
        assertThat(event.type()).isEqualTo("interactive");
        assertThat(event.text()).isEqualTo("Delivery");
        assertThat(event.choiceId()).isEqualTo("b1:delivery");
    }

    @Test
    void passesOnAPickedListRowWithItsTitleAndID() throws Exception {
        Queue published = listenForReceivedMessages();
        deliver(listReply(connectedNumber(UUID.randomUUID()), newWamid())).andExpect(status().isOk());
        MessageReceived event = nextEvent(published, 5000);
        assertThat(event.type()).isEqualTo("interactive");
        assertThat(event.text()).isEqualTo("Rye");
        assertThat(event.choiceId()).isEqualTo("l1:rye");
    }

    @Test
    void leavesTheChoiceOfATypedMessageEmpty() throws Exception {
        Queue published = listenForReceivedMessages();
        deliver(textMessage(connectedNumber(UUID.randomUUID()), newWamid())).andExpect(status().isOk());
        assertThat(nextEvent(published, 5000).choiceId()).isNull();
    }

    @Test
    void publishesAMessageMetaSendsTwiceOnlyOnce() throws Exception {
        Queue published = listenForReceivedMessages();
        String webhook = textMessage(connectedNumber(UUID.randomUUID()), newWamid());
        deliver(webhook).andExpect(status().isOk());
        deliver(webhook).andExpect(status().isOk());
        assertThat(nextEvent(published, 5000)).isNotNull();
        assertThat(nextEvent(published, 1000)).isNull();
    }

    @Test
    void dropsAMessageForANumberNoWorkspaceConnected(CapturedOutput output) throws Exception {
        Queue published = listenForReceivedMessages();
        String phoneNumberId = randomId();
        deliver(textMessage(phoneNumberId, newWamid())).andExpect(status().isOk());
        assertThat(nextEvent(published, 1000)).isNull();
        assertThat(output).contains("no workspace has connected phone number ID " + phoneNumberId);
    }

    @Test
    void opensTheCustomersReplyWindowInTheWorkspaceThatOwnsTheNumber() throws Exception {
        UUID ours = UUID.randomUUID();
        String phoneNumberId = connectedNumber(ours);
        deliver(textMessage(phoneNumberId, newWamid())).andExpect(status().isOk());
        assertThat(lastIncomingAt(phoneNumberId)).isEqualTo(Instant.ofEpochSecond(SENT_AT_SECONDS));
        assertThat(jdbc.queryForObject("SELECT workspace_id FROM reply_windows WHERE phone_number_id = ?", UUID.class, phoneNumberId)).isEqualTo(ours);
    }

    @Test
    void keepsTheReplyWindowWhenAnOlderMessageArrivesLate() throws Exception {
        String phoneNumberId = connectedNumber(UUID.randomUUID());
        deliver(textMessage(phoneNumberId, newWamid(), SENT_AT_SECONDS)).andExpect(status().isOk());
        deliver(textMessage(phoneNumberId, newWamid(), SENT_AT_SECONDS - 600)).andExpect(status().isOk());
        assertThat(lastIncomingAt(phoneNumberId)).isEqualTo(Instant.ofEpochSecond(SENT_AT_SECONDS));
    }

    private Instant lastIncomingAt(String phoneNumberId) {
        return jdbc.queryForObject("SELECT last_incoming_at FROM reply_windows WHERE phone_number_id = ? AND wa_id = ?", Timestamp.class, phoneNumberId, CUSTOMER_WA_ID).toInstant();
    }

    // Exclusive but not auto-delete: receiving with a timeout subscribes and unsubscribes, and an auto-delete queue would
    // disappear after the first message
    private Queue listenForReceivedMessages() {
        Queue queue = new Queue("test.message.received." + UUID.randomUUID(), false, true, false);
        rabbitAdmin.declareQueue(queue);
        rabbitAdmin.declareBinding(BindingBuilder.bind(queue).to(new TopicExchange(MessagingConfig.EVENTS_EXCHANGE)).with(MessageReceived.ROUTING_KEY));
        return queue;
    }

    private MessageReceived nextEvent(Queue queue, long timeoutMillis) {
        Message message = rabbit.receive(queue.getName(), timeoutMillis);
        if (message == null) return null;
        return jsonMapper.readValue(message.getBody(), MessageReceived.class);
    }

    // Straight into the table: connecting through the API needs a fake Meta, and that's WhatsAppAccountTests' job
    private String connectedNumber(UUID workspaceId) {
        String phoneNumberId = randomId();
        jdbc.update("INSERT INTO whatsapp_accounts (id, workspace_id, phone_number_id, waba_id, display_number, verified_name, access_token_encrypted, connected_at) VALUES (?, ?, ?, '1', '+1 555-000-1111', 'Test Shop', 'not-a-token', now())", UUID.randomUUID(), workspaceId, phoneNumberId);
        return phoneNumberId;
    }

    private ResultActions deliver(String body) throws Exception {
        return mockMvc.perform(post("/webhooks/meta").contentType(MediaType.APPLICATION_JSON).header("X-Hub-Signature-256", signatureOf(body)).content(body));
    }

    private static String textMessage(String phoneNumberId, String wamid) {
        return textMessage(phoneNumberId, wamid, SENT_AT_SECONDS);
    }

    private static String textMessage(String phoneNumberId, String wamid, long sentAtSeconds) {
        return """
                {"object":"whatsapp_business_account","entry":[{"id":"100000000000001","changes":[{"field":"messages","value":{"messaging_product":"whatsapp","metadata":{"display_phone_number":"15550001111","phone_number_id":"%s"},"contacts":[{"profile":{"name":"Sam"},"wa_id":"%s"}],"messages":[{"from":"%s","id":"%s","timestamp":"%d","type":"text","text":{"body":"Do you have this in green?"}}]}}]}]}""".formatted(phoneNumberId, CUSTOMER_WA_ID, CUSTOMER_WA_ID, wamid, sentAtSeconds);
    }

    // Meta's sample for a quick-reply button tapped under a template
    private static String quickReply(String phoneNumberId, String wamid) {
        return """
                {"object":"whatsapp_business_account","entry":[{"id":"100000000000001","changes":[{"field":"messages","value":{"messaging_product":"whatsapp","metadata":{"display_phone_number":"15550001111","phone_number_id":"%s"},"contacts":[{"profile":{"name":"Sam"},"wa_id":"%s"}],"messages":[{"context":{"from":"15550001111","id":"wamid.TEMPLATE"},"from":"%s","id":"%s","timestamp":"%d","type":"button","button":{"text":"On my way","payload":"On my way"}}]}}]}]}""".formatted(phoneNumberId, CUSTOMER_WA_ID, CUSTOMER_WA_ID, wamid, SENT_AT_SECONDS);
    }

    // Meta's sample for a reply button tapped under an interactive message
    private static String buttonReply(String phoneNumberId, String wamid) {
        return """
                {"object":"whatsapp_business_account","entry":[{"id":"100000000000001","changes":[{"field":"messages","value":{"messaging_product":"whatsapp","metadata":{"display_phone_number":"15550001111","phone_number_id":"%s"},"contacts":[{"profile":{"name":"Sam"},"wa_id":"%s"}],"messages":[{"context":{"from":"15550001111","id":"wamid.BUTTONS"},"from":"%s","id":"%s","timestamp":"%d","type":"interactive","interactive":{"type":"button_reply","button_reply":{"id":"b1:delivery","title":"Delivery"}}}]}}]}]}""".formatted(phoneNumberId, CUSTOMER_WA_ID, CUSTOMER_WA_ID, wamid, SENT_AT_SECONDS);
    }

    // Meta's sample for a row picked from a list message
    private static String listReply(String phoneNumberId, String wamid) {
        return """
                {"object":"whatsapp_business_account","entry":[{"id":"100000000000001","changes":[{"field":"messages","value":{"messaging_product":"whatsapp","metadata":{"display_phone_number":"15550001111","phone_number_id":"%s"},"contacts":[{"profile":{"name":"Sam"},"wa_id":"%s"}],"messages":[{"context":{"from":"15550001111","id":"wamid.LIST"},"from":"%s","id":"%s","timestamp":"%d","type":"interactive","interactive":{"type":"list_reply","list_reply":{"id":"l1:rye","title":"Rye","description":"Dark and dense"}}}]}}]}]}""".formatted(phoneNumberId, CUSTOMER_WA_ID, CUSTOMER_WA_ID, wamid, SENT_AT_SECONDS);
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
