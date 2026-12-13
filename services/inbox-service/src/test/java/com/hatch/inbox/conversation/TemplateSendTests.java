package com.hatch.inbox.conversation;

import static org.assertj.core.api.Assertions.assertThat;
import static org.awaitility.Awaitility.await;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.jwt;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.hatch.events.MessageReceived;
import com.hatch.events.MessageSend;
import com.hatch.events.MessageSent;
import com.hatch.inbox.TestcontainersConfiguration;
import com.hatch.inbox.messaging.MessagingConfig;
import com.hatch.inbox.tenancy.WorkspaceScope;
import com.hatch.inbox.tenancy.WorkspaceTenantResolver;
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
import org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.JwtRequestPostProcessor;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import tools.jackson.databind.json.JsonMapper;

// Templates go in through the API, as the template picker sends them, and out as message.send on RabbitMQ. The
// customer's earlier message goes in the way the listener stores it. Each test uses a new workspace.
@SpringBootTest
@AutoConfigureMockMvc
@Import(TestcontainersConfiguration.class)
class TemplateSendTests {

    private static final String PHONE_NUMBER_ID = "109876543210001";
    private static final String SAM = "15550002222";
    private static final String LINA = "4915112345678";
    private static final Duration PATIENCE = Duration.ofSeconds(10);
    // How long to wait to be sure a second message.send never comes
    private static final Duration NO_SECOND_ONE = Duration.ofSeconds(1);

    private final MockMvc mockMvc;
    private final JdbcTemplate jdbc;
    private final IncomingMessageService incomingMessages;
    private final AmqpAdmin rabbitAdmin;
    private final RabbitTemplate rabbit;
    private final JsonMapper jsonMapper;

    TemplateSendTests(@Autowired MockMvc mockMvc, @Autowired JdbcTemplate jdbc, @Autowired IncomingMessageService incomingMessages, @Autowired AmqpAdmin rabbitAdmin, @Autowired RabbitTemplate rabbit, @Autowired JsonMapper jsonMapper) {
        this.mockMvc = mockMvc;
        this.jdbc = jdbc;
        this.incomingMessages = incomingMessages;
        this.rabbitAdmin = rabbitAdmin;
        this.rabbit = rabbit;
        this.jsonMapper = jsonMapper;
    }

    @Test
    void sendsATemplateAfterTheWindowHasClosed() throws Exception {
        Queue sendRequests = listenForSendRequests();
        UUID ours = UUID.randomUUID();
        UUID conversation = conversationWithMessageFrom(ours, SAM, Instant.now().minus(Duration.ofHours(25)));
        UUID messageId = UUID.randomUUID();
        sendTemplate(ours, conversation, orderReady(messageId, List.of("Sam", "#2001"))).andExpect(status().isCreated()).andExpect(jsonPath("$.id").value(messageId.toString()));
        MessageSend event = nextSendRequest(sendRequests, PATIENCE.toMillis());
        assertThat(event.messageId()).isEqualTo(messageId);
        assertThat(event.to()).isEqualTo(SAM);
        assertThat(event.type()).isEqualTo("template");
        assertThat(event.sender()).isEqualTo(MessageSend.Sender.AGENT);
        assertThat(event.template()).isEqualTo(new MessageSend.Template("order_ready", "en_US", List.of(), List.of("Sam", "#2001")));
    }

    @Test
    void showsTheTemplateInTheChatAsSendingWithItsFilledInText() throws Exception {
        UUID ours = UUID.randomUUID();
        UUID conversation = conversationWithMessageFrom(ours, SAM, Instant.now().minus(Duration.ofHours(25)));
        sendTemplate(ours, conversation, orderReady(UUID.randomUUID(), List.of("Sam", "#2001"))).andExpect(status().isCreated());
        ResultActions history = listMessages(ours, conversation);
        history.andExpect(jsonPath("$[1].type").value("template")).andExpect(jsonPath("$[1].text").value("Hi Sam, your order #2001 is ready"));
        history.andExpect(jsonPath("$[1].templateName").value("order_ready")).andExpect(jsonPath("$[1].templateLanguage").value("en_US"));
        history.andExpect(jsonPath("$[1].status").value("SENDING")).andExpect(jsonPath("$[1].sentByName").value("Ahmad"));
    }

    @Test
    void sendsATemplatePostedTwiceOnlyOnce() throws Exception {
        Queue sendRequests = listenForSendRequests();
        UUID ours = UUID.randomUUID();
        UUID conversation = conversationWithMessageFrom(ours, SAM, Instant.now());
        TemplateSendRequest request = orderReady(UUID.randomUUID(), List.of("Sam", "#2001"));
        sendTemplate(ours, conversation, request).andExpect(status().isCreated());
        sendTemplate(ours, conversation, request).andExpect(status().isCreated());
        assertThat(nextSendRequest(sendRequests, PATIENCE.toMillis())).isNotNull();
        assertThat(nextSendRequest(sendRequests, NO_SECOND_ONE.toMillis())).isNull();
    }

    @Test
    void refusesATemplateWithAnEmptyVariable() throws Exception {
        UUID ours = UUID.randomUUID();
        UUID conversation = conversationWithMessageFrom(ours, SAM, Instant.now());
        UUID messageId = UUID.randomUUID();
        sendTemplate(ours, conversation, orderReady(messageId, List.of("Sam", " "))).andExpect(status().isBadRequest()).andExpect(jsonPath("$.detail").value("Fill in every variable before sending."));
        assertThat(jdbc.queryForObject("SELECT count(*) FROM messages WHERE id = ?", Integer.class, messageId)).isZero();
    }

    @Test
    void refusesATemplateToAnotherWorkspacesConversation() throws Exception {
        UUID conversation = conversationWithMessageFrom(UUID.randomUUID(), SAM, Instant.now());
        sendTemplate(UUID.randomUUID(), conversation, orderReady(UUID.randomUUID(), List.of("Sam", "#2001"))).andExpect(status().isNotFound());
    }

    @Test
    void marksATemplateSentWhenMetaAcceptsIt() throws Exception {
        UUID ours = UUID.randomUUID();
        UUID conversation = conversationWithMessageFrom(ours, SAM, Instant.now().minus(Duration.ofHours(25)));
        UUID messageId = UUID.randomUUID();
        sendTemplate(ours, conversation, orderReady(messageId, List.of("Sam", "#2001"))).andExpect(status().isCreated());
        rabbit.convertAndSend(MessagingConfig.EVENTS_EXCHANGE, MessageSent.ROUTING_KEY, new MessageSent(UUID.randomUUID(), ours, Instant.now(), messageId, "wamid.TEST" + messageId));
        await().atMost(PATIENCE).until(() -> statusOf(messageId), "SENT"::equals);
    }

    private static TemplateSendRequest orderReady(UUID id, List<String> bodyValues) {
        return new TemplateSendRequest(id, "order_ready", "en_US", List.of(), bodyValues, "Hi Sam, your order #2001 is ready");
    }

    private ResultActions sendTemplate(UUID workspaceId, UUID conversationId, TemplateSendRequest template) throws Exception {
        String body = jsonMapper.writeValueAsString(template);
        MockHttpServletRequestBuilder request = post("/api/inbox/conversations/{id}/templates", conversationId).with(signedInAsAhmad()).header(WorkspaceTenantResolver.WORKSPACE_HEADER, workspaceId);
        return mockMvc.perform(request.contentType(MediaType.APPLICATION_JSON).content(body));
    }

    private UUID conversationWithMessageFrom(UUID workspaceId, String waId, Instant sentAt) {
        MessageReceived event = new MessageReceived(UUID.randomUUID(), workspaceId, Instant.now(), "wamid.TEST" + UUID.randomUUID(), PHONE_NUMBER_ID, waId, "Sam", "text", "Do you have this in green?", sentAt, null);
        WorkspaceScope.run(workspaceId, () -> incomingMessages.store(event));
        return jdbc.queryForObject("SELECT conv.id FROM conversations conv JOIN contacts c ON c.id = conv.contact_id WHERE c.workspace_id = ? AND c.wa_id = ?", UUID.class, workspaceId, waId);
    }

    private static JwtRequestPostProcessor signedInAsAhmad() {
        return jwt().jwt((token) -> token.subject("agent-1").claim("name", "Ahmad"));
    }

    private ResultActions listMessages(UUID workspaceId, UUID conversationId) throws Exception {
        return mockMvc.perform(get("/api/inbox/conversations/{id}/messages", conversationId).with(jwt()).header(WorkspaceTenantResolver.WORKSPACE_HEADER, workspaceId));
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
