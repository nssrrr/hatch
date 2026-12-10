package com.hatch.connector.sending;

import static org.assertj.core.api.Assertions.assertThat;
import static org.awaitility.Awaitility.await;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.jwt;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.hatch.connector.TestcontainersConfiguration;
import com.hatch.connector.account.FakeMeta;
import com.hatch.connector.messaging.MessagingConfig;
import com.hatch.connector.tenancy.WorkspaceTenantResolver;
import com.hatch.events.MessageSend;
import com.hatch.events.MessageSent;
import com.hatch.events.MessageStatus;
import java.sql.Timestamp;
import java.time.Duration;
import java.time.Instant;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.amqp.core.AmqpAdmin;
import org.springframework.amqp.core.BindingBuilder;
import org.springframework.amqp.core.Message;
import org.springframework.amqp.core.Queue;
import org.springframework.amqp.core.TopicExchange;
import org.springframework.amqp.rabbit.core.RabbitTemplate;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import tools.jackson.databind.json.JsonMapper;

// message.send goes in through RabbitMQ, like the inbox's; Meta is the fake one. Numbers are connected through the API,
// so their access tokens are stored the real way, encrypted.
@SpringBootTest(properties = "hatch.encryption-key=" + OutgoingMessageTests.ENCRYPTION_KEY)
@AutoConfigureMockMvc
@Import(TestcontainersConfiguration.class)
class OutgoingMessageTests {

    static final String ENCRYPTION_KEY = "fedcba9876543210fedcba9876543210fedcba9876543210fedcba9876543210";
    private static final String CUSTOMER_WA_ID = "15550002222";
    private static final Duration PATIENCE = Duration.ofSeconds(10);

    private static final FakeMeta meta = FakeMeta.start();

    private final MockMvc mockMvc;
    private final JdbcTemplate jdbc;
    private final AmqpAdmin rabbitAdmin;
    private final RabbitTemplate rabbit;
    private final JsonMapper jsonMapper;

    OutgoingMessageTests(@Autowired MockMvc mockMvc, @Autowired JdbcTemplate jdbc, @Autowired AmqpAdmin rabbitAdmin, @Autowired RabbitTemplate rabbit, @Autowired JsonMapper jsonMapper) {
        this.mockMvc = mockMvc;
        this.jdbc = jdbc;
        this.rabbitAdmin = rabbitAdmin;
        this.rabbit = rabbit;
        this.jsonMapper = jsonMapper;
    }

    @DynamicPropertySource
    static void pointAtFakeMeta(DynamicPropertyRegistry registry) {
        registry.add("hatch.meta.graph-url", meta::url);
    }

    @Test
    void sendsTheMessageThroughMeta() throws Exception {
        UUID ours = UUID.randomUUID();
        String phoneNumberId = connectedNumber(ours);
        sendInOpenChat(textTo(ours, phoneNumberId, UUID.randomUUID()));
        FakeMeta.SentText sent = await().atMost(PATIENCE).until(() -> sentFrom(phoneNumberId), (text) -> text != null);
        assertThat(sent.to()).isEqualTo(CUSTOMER_WA_ID);
        assertThat(sent.text()).isEqualTo("Yes, in green too!");
    }

    @Test
    void announcesTheWamidMetaGaveTheMessage() throws Exception {
        Queue published = listenFor(MessageSent.ROUTING_KEY);
        UUID ours = UUID.randomUUID();
        String phoneNumberId = connectedNumber(ours);
        UUID messageId = UUID.randomUUID();
        sendInOpenChat(textTo(ours, phoneNumberId, messageId));
        MessageSent event = nextEvent(published, MessageSent.class, PATIENCE.toMillis());
        assertThat(event.workspaceId()).isEqualTo(ours);
        assertThat(event.messageId()).isEqualTo(messageId);
        assertThat(event.wamid()).isEqualTo(sentFrom(phoneNumberId).wamid());
    }

    @Test
    void sendsAMessageRequestedTwiceOnce() throws Exception {
        Queue published = listenFor(MessageSent.ROUTING_KEY);
        UUID ours = UUID.randomUUID();
        String phoneNumberId = connectedNumber(ours);
        MessageSend request = textTo(ours, phoneNumberId, UUID.randomUUID());
        sendInOpenChat(request);
        assertThat(nextEvent(published, MessageSent.class, PATIENCE.toMillis())).isNotNull();
        publish(request);
        assertThat(nextEvent(published, MessageSent.class, 2000)).isNull();
        assertThat(sentCountFrom(phoneNumberId)).isEqualTo(1);
    }

    @Test
    void reportsAMessageMetaRefusedAsFailedWithMetasReason() throws Exception {
        Queue published = listenFor(MessageStatus.ROUTING_KEY);
        UUID ours = UUID.randomUUID();
        MessageSend request = textTo(ours, connectedNumber(ours), UUID.randomUUID(), FakeMeta.NOT_ALLOWED_RECIPIENT);
        sendInOpenChat(request);
        MessageStatus status = nextEvent(published, MessageStatus.class, PATIENCE.toMillis());
        assertThat(status.messageId()).isEqualTo(request.messageId());
        assertThat(status.workspaceId()).isEqualTo(ours);
        assertThat(status.status()).isEqualTo(MessageStatus.Status.FAILED);
        assertThat(status.reason()).isEqualTo("(#131030) Recipient phone number not in allowed list");
        assertThat(status.wamid()).isNull();
    }

    @Test
    void triesMetaThreeTimesBeforeReportingItUnreachable() throws Exception {
        Queue published = listenFor(MessageStatus.ROUTING_KEY);
        UUID ours = UUID.randomUUID();
        sendInOpenChat(textTo(ours, connectedNumber(ours), UUID.randomUUID(), FakeMeta.UNREACHABLE_RECIPIENT));
        MessageStatus status = nextEvent(published, MessageStatus.class, PATIENCE.toMillis());
        assertThat(status.status()).isEqualTo(MessageStatus.Status.FAILED);
        assertThat(status.reason()).isEqualTo(OutgoingMessageService.META_UNREACHABLE);
        assertThat(meta.sendAttempts()).filteredOn(FakeMeta.UNREACHABLE_RECIPIENT::equals).hasSize(3);
    }

    @Test
    void neverSendsFromANumberAnotherWorkspaceConnected() throws Exception {
        String theirNumber = connectedNumber(UUID.randomUUID());
        MessageSend request = textTo(UUID.randomUUID(), theirNumber, UUID.randomUUID());
        sendInOpenChat(request);
        Message deadLetter = rabbit.receive(MessagingConfig.MESSAGE_SEND_DEAD_LETTERS, PATIENCE.toMillis());
        assertThat(deadLetter).isNotNull();
        assertThat(new String(deadLetter.getBody())).contains(request.messageId().toString());
        assertThat(sentCountFrom(theirNumber)).isZero();
    }

    @Test
    void refusesAMessageToACustomerWhoHasNotWrittenIn24Hours() throws Exception {
        Queue published = listenFor(MessageStatus.ROUTING_KEY);
        UUID ours = UUID.randomUUID();
        String phoneNumberId = connectedNumber(ours);
        MessageSend request = textTo(ours, phoneNumberId, UUID.randomUUID());
        customerWrote(request, Instant.now().minus(Duration.ofHours(25)));
        publish(request);
        MessageStatus status = nextEvent(published, MessageStatus.class, PATIENCE.toMillis());
        assertThat(status.messageId()).isEqualTo(request.messageId());
        assertThat(status.status()).isEqualTo(MessageStatus.Status.FAILED);
        assertThat(status.reason()).isEqualTo(OutgoingMessageService.WINDOW_CLOSED);
        assertThat(sentCountFrom(phoneNumberId)).isZero();
    }

    @Test
    void refusesAMessageToACustomerWhoNeverWrote() throws Exception {
        Queue published = listenFor(MessageStatus.ROUTING_KEY);
        UUID ours = UUID.randomUUID();
        String phoneNumberId = connectedNumber(ours);
        publish(textTo(ours, phoneNumberId, UUID.randomUUID()));
        MessageStatus status = nextEvent(published, MessageStatus.class, PATIENCE.toMillis());
        assertThat(status.reason()).isEqualTo(OutgoingMessageService.WINDOW_CLOSED);
        assertThat(sentCountFrom(phoneNumberId)).isZero();
    }

    private String connectedNumber(UUID workspaceId) throws Exception {
        String wabaId = meta.addBusinessAccount();
        String phoneNumberId = meta.addNumber(wabaId);
        String body = """
                {"phoneNumberId":"%s","wabaId":"%s","accessToken":"%s"}""".formatted(phoneNumberId, wabaId, FakeMeta.VALID_TOKEN);
        MockHttpServletRequestBuilder request = post("/api/whatsapp/accounts").with(jwt()).header(WorkspaceTenantResolver.WORKSPACE_HEADER, workspaceId.toString());
        mockMvc.perform(request.contentType(MediaType.APPLICATION_JSON).content(body)).andExpect(status().isOk());
        return phoneNumberId;
    }

    private void publish(MessageSend request) {
        rabbit.convertAndSend(MessagingConfig.EVENTS_EXCHANGE, MessageSend.ROUTING_KEY, request);
    }

    // As if the customer wrote an hour ago, so the message is inside the 24-hour window
    private void sendInOpenChat(MessageSend request) {
        customerWrote(request, Instant.now().minus(Duration.ofHours(1)));
        publish(request);
    }

    // Straight into the table: incoming messages are IncomingMessageTests' job, and need a signed webhook
    private void customerWrote(MessageSend request, Instant sentAt) {
        jdbc.update("INSERT INTO reply_windows (id, workspace_id, phone_number_id, wa_id, last_incoming_at) VALUES (?, ?, ?, ?, ?)", UUID.randomUUID(), request.workspaceId(), request.phoneNumberId(), request.to(), Timestamp.from(sentAt));
    }

    private FakeMeta.SentText sentFrom(String phoneNumberId) {
        for (FakeMeta.SentText sent : meta.sentTexts()) {
            if (sent.phoneNumberId().equals(phoneNumberId)) return sent;
        }
        return null;
    }

    private long sentCountFrom(String phoneNumberId) {
        return meta.sentTexts().stream().filter((sent) -> sent.phoneNumberId().equals(phoneNumberId)).count();
    }

    // Exclusive but not auto-delete: receiving with a timeout subscribes and unsubscribes, and an auto-delete queue would
    // disappear after the first message
    private Queue listenFor(String routingKey) {
        Queue queue = new Queue("test." + routingKey + "." + UUID.randomUUID(), false, true, false);
        rabbitAdmin.declareQueue(queue);
        rabbitAdmin.declareBinding(BindingBuilder.bind(queue).to(new TopicExchange(MessagingConfig.EVENTS_EXCHANGE)).with(routingKey));
        return queue;
    }

    private <T> T nextEvent(Queue queue, Class<T> type, long timeoutMillis) {
        Message message = rabbit.receive(queue.getName(), timeoutMillis);
        if (message == null) return null;
        return jsonMapper.readValue(message.getBody(), type);
    }

    private static MessageSend textTo(UUID workspaceId, String phoneNumberId, UUID messageId) {
        return textTo(workspaceId, phoneNumberId, messageId, CUSTOMER_WA_ID);
    }

    private static MessageSend textTo(UUID workspaceId, String phoneNumberId, UUID messageId, String to) {
        return new MessageSend(UUID.randomUUID(), workspaceId, Instant.now(), messageId, phoneNumberId, to, "text", "Yes, in green too!", MessageSend.Sender.AGENT);
    }
}
