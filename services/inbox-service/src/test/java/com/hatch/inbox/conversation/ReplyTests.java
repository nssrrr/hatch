package com.hatch.inbox.conversation;

import static org.assertj.core.api.Assertions.assertThat;
import static org.awaitility.Awaitility.await;
import static org.hamcrest.Matchers.contains;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.jwt;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.hatch.events.MessageReceived;
import com.hatch.events.MessageSend;
import com.hatch.events.MessageSent;
import com.hatch.events.MessageStatus;
import com.hatch.inbox.TestcontainersConfiguration;
import com.hatch.inbox.messaging.MessagingConfig;
import com.hatch.inbox.tenancy.WorkspaceScope;
import com.hatch.inbox.tenancy.WorkspaceTenantResolver;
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
import org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.JwtRequestPostProcessor;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import tools.jackson.databind.json.JsonMapper;

// Replies go in through the API, as the composer sends them, and out as message.send on RabbitMQ. The customer's message
// that opens the 24-hour window goes in the way the listener stores it. Each test uses a new workspace.
@SpringBootTest
@AutoConfigureMockMvc
@Import(TestcontainersConfiguration.class)
class ReplyTests {

    private static final String PHONE_NUMBER_ID = "109876543210001";
    private static final String SAM = "15550002222";
    private static final String LINA = "4915112345678";
    private static final Duration PATIENCE = Duration.ofSeconds(10);

    private final MockMvc mockMvc;
    private final JdbcTemplate jdbc;
    private final IncomingMessageService incomingMessages;
    private final AmqpAdmin rabbitAdmin;
    private final RabbitTemplate rabbit;
    private final JsonMapper jsonMapper;

    ReplyTests(@Autowired MockMvc mockMvc, @Autowired JdbcTemplate jdbc, @Autowired IncomingMessageService incomingMessages, @Autowired AmqpAdmin rabbitAdmin, @Autowired RabbitTemplate rabbit, @Autowired JsonMapper jsonMapper) {
        this.mockMvc = mockMvc;
        this.jdbc = jdbc;
        this.incomingMessages = incomingMessages;
        this.rabbitAdmin = rabbitAdmin;
        this.rabbit = rabbit;
        this.jsonMapper = jsonMapper;
    }

    @Test
    void showsAReplyAsSendingWithWhoSentIt() throws Exception {
        UUID ours = UUID.randomUUID();
        UUID conversation = conversationWithMessageFrom(ours, SAM, Instant.now());
        UUID replyId = UUID.randomUUID();
        reply(ours, conversation, replyId, "Yes, in green too!").andExpect(status().isCreated()).andExpect(jsonPath("$.id").value(replyId.toString()));
        ResultActions history = listMessages(ours, conversation);
        history.andExpect(jsonPath("$[1].direction").value("OUTGOING")).andExpect(jsonPath("$[1].text").value("Yes, in green too!"));
        history.andExpect(jsonPath("$[1].status").value("SENDING")).andExpect(jsonPath("$[1].sentByName").value("Ahmad"));
    }

    @Test
    void asksTheConnectorToSendTheReply() throws Exception {
        Queue sendRequests = listenForSendRequests();
        UUID ours = UUID.randomUUID();
        UUID conversation = conversationWithMessageFrom(ours, SAM, Instant.now());
        UUID replyId = UUID.randomUUID();
        reply(ours, conversation, replyId, "Yes, in green too!").andExpect(status().isCreated());
        MessageSend event = nextSendRequest(sendRequests, PATIENCE.toMillis());
        assertThat(event.workspaceId()).isEqualTo(ours);
        assertThat(event.messageId()).isEqualTo(replyId);
        assertThat(event.phoneNumberId()).isEqualTo(PHONE_NUMBER_ID);
        assertThat(event.to()).isEqualTo(SAM);
        assertThat(event.type()).isEqualTo("text");
        assertThat(event.text()).isEqualTo("Yes, in green too!");
    }

    @Test
    void sendsAReplyPostedTwiceOnlyOnce() throws Exception {
        Queue sendRequests = listenForSendRequests();
        UUID ours = UUID.randomUUID();
        UUID conversation = conversationWithMessageFrom(ours, SAM, Instant.now());
        UUID replyId = UUID.randomUUID();
        reply(ours, conversation, replyId, "Yes!").andExpect(status().isCreated());
        reply(ours, conversation, replyId, "Yes!").andExpect(status().isCreated()).andExpect(jsonPath("$.id").value(replyId.toString()));
        assertThat(nextSendRequest(sendRequests, PATIENCE.toMillis())).isNotNull();
        assertThat(nextSendRequest(sendRequests, 1000)).isNull();
        assertThat(jdbc.queryForObject("SELECT count(*) FROM messages WHERE id = ?", Integer.class, replyId)).isEqualTo(1);
    }

    @Test
    void movesTheConversationToTheTopWhenReplying() throws Exception {
        UUID ours = UUID.randomUUID();
        UUID samsConversation = conversationWithMessageFrom(ours, SAM, Instant.now().minusSeconds(120));
        conversationWithMessageFrom(ours, LINA, Instant.now().minusSeconds(60));
        reply(ours, samsConversation, UUID.randomUUID(), "Yes!").andExpect(status().isCreated());
        listConversations(ours).andExpect(jsonPath("$[*].contactWaId").value(contains(SAM, LINA)));
    }

    @Test
    void refusesAReplyMoreThan24HoursAfterTheCustomersLastMessage() throws Exception {
        UUID ours = UUID.randomUUID();
        UUID conversation = conversationWithMessageFrom(ours, SAM, Instant.now().minus(Duration.ofHours(25)));
        UUID replyId = UUID.randomUUID();
        reply(ours, conversation, replyId, "Sorry for the wait!").andExpect(status().isConflict());
        assertThat(jdbc.queryForObject("SELECT count(*) FROM messages WHERE id = ?", Integer.class, replyId)).isZero();
    }

    @Test
    void refusesAnEmptyReply() throws Exception {
        UUID ours = UUID.randomUUID();
        UUID conversation = conversationWithMessageFrom(ours, SAM, Instant.now());
        reply(ours, conversation, UUID.randomUUID(), "   ").andExpect(status().isBadRequest()).andExpect(jsonPath("$.detail").value("Type a message before sending."));
    }

    @Test
    void refusesAReplyToAnotherWorkspacesConversation() throws Exception {
        UUID theirs = UUID.randomUUID();
        UUID conversation = conversationWithMessageFrom(theirs, SAM, Instant.now());
        reply(UUID.randomUUID(), conversation, UUID.randomUUID(), "Hi!").andExpect(status().isNotFound());
    }

    @Test
    void marksAReplySentWhenMetaAcceptsIt() throws Exception {
        UUID ours = UUID.randomUUID();
        UUID conversation = conversationWithMessageFrom(ours, SAM, Instant.now());
        UUID replyId = UUID.randomUUID();
        reply(ours, conversation, replyId, "Yes!").andExpect(status().isCreated());
        String wamid = "wamid.TEST" + UUID.randomUUID();
        rabbit.convertAndSend(MessagingConfig.EVENTS_EXCHANGE, MessageSent.ROUTING_KEY, new MessageSent(UUID.randomUUID(), ours, Instant.now(), replyId, wamid));
        await().atMost(PATIENCE).until(() -> "SENT".equals(statusOf(replyId)));
        assertThat(jdbc.queryForObject("SELECT wamid FROM messages WHERE id = ?", String.class, replyId)).isEqualTo(wamid);
    }

    @Test
    void showsTheTicksMetaReports() throws Exception {
        UUID ours = UUID.randomUUID();
        UUID replyId = replyTo(ours, conversationWithMessageFrom(ours, SAM, Instant.now()));
        publishStatus(ours, replyId, MessageStatus.Status.DELIVERED, null);
        await().atMost(PATIENCE).until(() -> "DELIVERED".equals(statusOf(replyId)));
        publishStatus(ours, replyId, MessageStatus.Status.READ, null);
        await().atMost(PATIENCE).until(() -> "READ".equals(statusOf(replyId)));
    }

    @Test
    void neverMovesAReplyBackwards() throws Exception {
        UUID ours = UUID.randomUUID();
        UUID replyId = replyTo(ours, conversationWithMessageFrom(ours, SAM, Instant.now()));
        publishStatus(ours, replyId, MessageStatus.Status.READ, null);
        await().atMost(PATIENCE).until(() -> "READ".equals(statusOf(replyId)));
        publishStatus(ours, replyId, MessageStatus.Status.DELIVERED, null);
        await().during(Duration.ofSeconds(1)).atMost(PATIENCE).until(() -> "READ".equals(statusOf(replyId)));
    }

    @Test
    void ignoresAFailureAfterTheCustomerReadTheReply() throws Exception {
        UUID ours = UUID.randomUUID();
        UUID replyId = replyTo(ours, conversationWithMessageFrom(ours, SAM, Instant.now()));
        publishStatus(ours, replyId, MessageStatus.Status.READ, null);
        await().atMost(PATIENCE).until(() -> "READ".equals(statusOf(replyId)));
        publishStatus(ours, replyId, MessageStatus.Status.FAILED, "Arrived too late to count");
        await().during(Duration.ofSeconds(1)).atMost(PATIENCE).until(() -> "READ".equals(statusOf(replyId)));
    }

    @Test
    void showsWhyAReplyFailed() throws Exception {
        UUID ours = UUID.randomUUID();
        UUID conversation = conversationWithMessageFrom(ours, SAM, Instant.now());
        UUID replyId = replyTo(ours, conversation);
        publishStatus(ours, replyId, MessageStatus.Status.FAILED, "Recipient phone number not in allowed list");
        await().atMost(PATIENCE).until(() -> "FAILED".equals(statusOf(replyId)));
        ResultActions history = listMessages(ours, conversation);
        history.andExpect(jsonPath("$[1].status").value("FAILED")).andExpect(jsonPath("$[1].failureReason").value("Recipient phone number not in allowed list"));
    }

    private UUID replyTo(UUID workspaceId, UUID conversation) throws Exception {
        UUID replyId = UUID.randomUUID();
        reply(workspaceId, conversation, replyId, "Yes!").andExpect(status().isCreated());
        return replyId;
    }

    private void publishStatus(UUID workspaceId, UUID replyId, MessageStatus.Status status, String reason) {
        MessageStatus event = new MessageStatus(UUID.randomUUID(), workspaceId, Instant.now(), replyId, "wamid.TEST" + replyId, status, reason, Instant.now());
        rabbit.convertAndSend(MessagingConfig.EVENTS_EXCHANGE, MessageStatus.ROUTING_KEY, event);
    }

    private UUID conversationWithMessageFrom(UUID workspaceId, String waId, Instant sentAt) {
        MessageReceived event = new MessageReceived(UUID.randomUUID(), workspaceId, Instant.now(), "wamid.TEST" + UUID.randomUUID(), PHONE_NUMBER_ID, waId, "Sam", "text", "Do you have this in green?", sentAt, null);
        WorkspaceScope.run(workspaceId, () -> incomingMessages.store(event));
        return jdbc.queryForObject("SELECT v.id FROM conversations v JOIN contacts c ON c.id = v.contact_id WHERE c.workspace_id = ? AND c.wa_id = ?", UUID.class, workspaceId, waId);
    }

    private ResultActions reply(UUID workspaceId, UUID conversationId, UUID replyId, String text) throws Exception {
        String body = jsonMapper.writeValueAsString(new ReplyRequest(replyId, text));
        MockHttpServletRequestBuilder request = post("/api/inbox/conversations/{id}/messages", conversationId).with(signedInAsAhmad()).header(WorkspaceTenantResolver.WORKSPACE_HEADER, workspaceId);
        return mockMvc.perform(request.contentType(MediaType.APPLICATION_JSON).content(body));
    }

    private static JwtRequestPostProcessor signedInAsAhmad() {
        return jwt().jwt((token) -> token.subject("agent-1").claim("name", "Ahmad"));
    }

    private ResultActions listMessages(UUID workspaceId, UUID conversationId) throws Exception {
        return mockMvc.perform(get("/api/inbox/conversations/{id}/messages", conversationId).with(jwt()).header(WorkspaceTenantResolver.WORKSPACE_HEADER, workspaceId));
    }

    private ResultActions listConversations(UUID workspaceId) throws Exception {
        return mockMvc.perform(get("/api/inbox/conversations").with(jwt()).header(WorkspaceTenantResolver.WORKSPACE_HEADER, workspaceId));
    }

    private String statusOf(UUID messageId) {
        return jdbc.queryForObject("SELECT status FROM messages WHERE id = ?", String.class, messageId);
    }

    // Exclusive but not auto-delete: receiving with a timeout subscribes and unsubscribes, and an auto-delete queue would
    // disappear after the first message
    private Queue listenForSendRequests() {
        Queue queue = new Queue("test.message.send." + UUID.randomUUID(), false, true, false);
        rabbitAdmin.declareQueue(queue);
        rabbitAdmin.declareBinding(BindingBuilder.bind(queue).to(new TopicExchange(MessagingConfig.EVENTS_EXCHANGE)).with(MessageSend.ROUTING_KEY));
        return queue;
    }

    private MessageSend nextSendRequest(Queue queue, long timeoutMillis) {
        Message message = rabbit.receive(queue.getName(), timeoutMillis);
        if (message == null) return null;
        return jsonMapper.readValue(message.getBody(), MessageSend.class);
    }
}
