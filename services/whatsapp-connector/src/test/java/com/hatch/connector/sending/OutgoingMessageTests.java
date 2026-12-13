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
import java.util.List;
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
import tools.jackson.databind.JsonNode;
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
    private static final String HELLO_WORLD = "[{\"type\":\"BODY\",\"text\":\"Welcome!\"}]";
    private static final String ORDER_READY = "[{\"type\":\"HEADER\",\"format\":\"TEXT\",\"text\":\"Order {{1}}\"},{\"type\":\"BODY\",\"text\":\"Hi {{1}}, your order {{2}} is ready\"},{\"type\":\"BUTTONS\",\"buttons\":[{\"type\":\"QUICK_REPLY\",\"text\":\"On my way\"}]}]";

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

    @Test
    void sendsReplyButtonsAsMetasInteractiveMessage() throws Exception {
        UUID ours = UUID.randomUUID();
        String phoneNumberId = connectedNumber(ours);
        sendInOpenChat(buttonsTo(ours, phoneNumberId));
        FakeMeta.SentInteractive sent = await().atMost(PATIENCE).until(() -> interactiveSentFrom(phoneNumberId), (interactive) -> interactive != null);
        assertThat(sent.interactive().get("type").asString()).isEqualTo("button");
        assertThat(sent.interactive().get("body").get("text").asString()).isEqualTo("Pick up or delivery?");
        JsonNode buttons = sent.interactive().get("action").get("buttons");
        assertThat(buttons.size()).isEqualTo(2);
        assertThat(buttons.get(0).get("type").asString()).isEqualTo("reply");
        assertThat(buttons.get(0).get("reply").get("id").asString()).isEqualTo("b1:pickup");
        assertThat(buttons.get(1).get("reply").get("title").asString()).isEqualTo("Delivery");
    }

    @Test
    void sendsAListAsMetasInteractiveMessageWithOneSection() throws Exception {
        UUID ours = UUID.randomUUID();
        String phoneNumberId = connectedNumber(ours);
        List<MessageSend.Interactive.Choice> choices = List.of(new MessageSend.Interactive.Choice("l1:sourdough", "Sourdough", "Our house loaf"), new MessageSend.Interactive.Choice("l1:rye", "Rye", null));
        MessageSend.Interactive list = new MessageSend.Interactive("list", "See the breads", choices);
        sendInOpenChat(new MessageSend(UUID.randomUUID(), ours, Instant.now(), UUID.randomUUID(), phoneNumberId, CUSTOMER_WA_ID, "interactive", "Which bread?", MessageSend.Sender.BOT, null, list));
        FakeMeta.SentInteractive sent = await().atMost(PATIENCE).until(() -> interactiveSentFrom(phoneNumberId), (interactive) -> interactive != null);
        assertThat(sent.interactive().get("type").asString()).isEqualTo("list");
        JsonNode action = sent.interactive().get("action");
        assertThat(action.get("button").asString()).isEqualTo("See the breads");
        JsonNode rows = action.get("sections").get(0).get("rows");
        assertThat(rows.get(0).get("id").asString()).isEqualTo("l1:sourdough");
        assertThat(rows.get(0).get("description").asString()).isEqualTo("Our house loaf");
        assertThat(rows.get(1).has("description")).isFalse();
    }

    @Test
    void refusesButtonsToACustomerWhoseWindowHasClosed() throws Exception {
        Queue published = listenFor(MessageStatus.ROUTING_KEY);
        UUID ours = UUID.randomUUID();
        MessageSend request = buttonsTo(ours, connectedNumber(ours));
        customerWrote(request, Instant.now().minus(Duration.ofHours(25)));
        publish(request);
        MessageStatus status = nextEvent(published, MessageStatus.class, PATIENCE.toMillis());
        assertThat(status.status()).isEqualTo(MessageStatus.Status.FAILED);
        assertThat(interactiveSentFrom(request.phoneNumberId())).isNull();
    }

    @Test
    void sendsAnApprovedTemplateToACustomerWhoseWindowHasClosed() throws Exception {
        Queue published = listenFor(MessageSent.ROUTING_KEY);
        UUID ours = UUID.randomUUID();
        String phoneNumberId = connectedNumber(ours);
        MessageSend request = templateTo(ours, phoneNumberId, "hello_world", List.of(), List.of());
        customerWrote(request, Instant.now().minus(Duration.ofHours(25)));
        storeTemplate(request, "hello_world", "APPROVED", HELLO_WORLD);
        publish(request);
        MessageSent event = nextEvent(published, MessageSent.class, PATIENCE.toMillis());
        FakeMeta.SentTemplate sent = templateSentFrom(phoneNumberId);
        assertThat(event.messageId()).isEqualTo(request.messageId());
        assertThat(event.wamid()).isEqualTo(sent.wamid());
        assertThat(sent.to()).isEqualTo(CUSTOMER_WA_ID);
        assertThat(sent.template().toString()).isEqualTo("{\"name\":\"hello_world\",\"language\":{\"code\":\"en_US\"}}");
    }

    @Test
    void sendsEachVariablesValueInOrder() throws Exception {
        Queue published = listenFor(MessageSent.ROUTING_KEY);
        UUID ours = UUID.randomUUID();
        String phoneNumberId = connectedNumber(ours);
        MessageSend request = templateTo(ours, phoneNumberId, "order_ready", List.of("#2001"), List.of("Sam", "#2001"));
        storeTemplate(request, "order_ready", "APPROVED", ORDER_READY);
        publish(request);
        assertThat(nextEvent(published, MessageSent.class, PATIENCE.toMillis())).isNotNull();
        String components = templateSentFrom(phoneNumberId).template().get("components").toString();
        assertThat(components).isEqualTo("[{\"type\":\"header\",\"parameters\":[{\"type\":\"text\",\"text\":\"#2001\"}]},{\"type\":\"body\",\"parameters\":[{\"type\":\"text\",\"text\":\"Sam\"},{\"type\":\"text\",\"text\":\"#2001\"}]}]");
    }

    @Test
    void refusesATemplateThatIsNotApproved() throws Exception {
        MessageSend request = templateRequest("hello_world", List.of());
        storeTemplate(request, "hello_world", "PAUSED", HELLO_WORLD);
        assertRefused(request, "Only approved templates can be sent, and “hello_world” is paused.");
    }

    @Test
    void refusesATemplateTheNumbersBusinessAccountDoesNotHave() throws Exception {
        MessageSend request = templateRequest("hello_world", List.of());
        assertRefused(request, "The template “hello_world” (en_US) isn’t in this number’s WhatsApp Business Account. Sync the templates and pick it again.");
    }

    @Test
    void refusesATemplateWithoutAValueForEachVariable() throws Exception {
        MessageSend request = templateRequest("order_ready", List.of("Sam"));
        storeTemplate(request, "order_ready", "APPROVED", ORDER_READY);
        assertRefused(request, "The template “order_ready” needs 1 value for its header, and got 0.");
    }

    @Test
    void refusesATemplateWithAnImageAtTheTop() throws Exception {
        MessageSend request = templateRequest("weekend_offer", List.of());
        storeTemplate(request, "weekend_offer", "APPROVED", "[{\"type\":\"HEADER\",\"format\":\"IMAGE\"},{\"type\":\"BODY\",\"text\":\"20% off\"}]");
        assertRefused(request, "The template “weekend_offer” has an image at the top, which Hatch can’t send yet.");
    }

    private MessageSend templateRequest(String name, List<String> bodyValues) throws Exception {
        UUID ours = UUID.randomUUID();
        return templateTo(ours, connectedNumber(ours), name, List.of(), bodyValues);
    }

    private void assertRefused(MessageSend request, String reason) {
        Queue published = listenFor(MessageStatus.ROUTING_KEY);
        publish(request);
        MessageStatus status = nextEvent(published, MessageStatus.class, PATIENCE.toMillis());
        assertThat(status.messageId()).isEqualTo(request.messageId());
        assertThat(status.status()).isEqualTo(MessageStatus.Status.FAILED);
        assertThat(status.reason()).isEqualTo(reason);
        assertThat(templateSentFrom(request.phoneNumberId())).isNull();
    }

    // Straight into the table, in the number's business account: syncing is TemplateTests' job
    private void storeTemplate(MessageSend request, String name, String status, String components) {
        String wabaId = jdbc.queryForObject("SELECT waba_id FROM whatsapp_accounts WHERE phone_number_id = ?", String.class, request.phoneNumberId());
        jdbc.update("INSERT INTO templates (id, workspace_id, waba_id, meta_template_id, name, language, category, status, components, synced_at) VALUES (?, ?, ?, ?, ?, 'en_US', 'UTILITY', ?, ?::jsonb, now())", UUID.randomUUID(), request.workspaceId(), wabaId, UUID.randomUUID().toString(), name, status, components);
    }

    private FakeMeta.SentInteractive interactiveSentFrom(String phoneNumberId) {
        for (FakeMeta.SentInteractive sent : meta.sentInteractives()) {
            if (sent.phoneNumberId().equals(phoneNumberId)) return sent;
        }
        return null;
    }

    private static MessageSend buttonsTo(UUID workspaceId, String phoneNumberId) {
        List<MessageSend.Interactive.Choice> choices = List.of(new MessageSend.Interactive.Choice("b1:pickup", "Pick up", null), new MessageSend.Interactive.Choice("b1:delivery", "Delivery", null));
        MessageSend.Interactive buttons = new MessageSend.Interactive("buttons", null, choices);
        return new MessageSend(UUID.randomUUID(), workspaceId, Instant.now(), UUID.randomUUID(), phoneNumberId, CUSTOMER_WA_ID, "interactive", "Pick up or delivery?", MessageSend.Sender.BOT, null, buttons);
    }

    private FakeMeta.SentTemplate templateSentFrom(String phoneNumberId) {
        for (FakeMeta.SentTemplate sent : meta.sentTemplates()) {
            if (sent.phoneNumberId().equals(phoneNumberId)) return sent;
        }
        return null;
    }

    private static MessageSend templateTo(UUID workspaceId, String phoneNumberId, String name, List<String> headerValues, List<String> bodyValues) {
        MessageSend.Template template = new MessageSend.Template(name, "en_US", headerValues, bodyValues);
        return new MessageSend(UUID.randomUUID(), workspaceId, Instant.now(), UUID.randomUUID(), phoneNumberId, CUSTOMER_WA_ID, "template", "Hello", MessageSend.Sender.AGENT, template, null);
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
        return new MessageSend(UUID.randomUUID(), workspaceId, Instant.now(), messageId, phoneNumberId, to, "text", "Yes, in green too!", MessageSend.Sender.AGENT, null, null);
    }
}
