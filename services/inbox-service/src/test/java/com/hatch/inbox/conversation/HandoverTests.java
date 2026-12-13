package com.hatch.inbox.conversation;

import static org.assertj.core.api.Assertions.assertThat;
import static org.awaitility.Awaitility.await;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.jwt;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.hatch.events.ConversationHandedBack;
import com.hatch.events.ConversationHandedOver;
import com.hatch.events.ConversationTakenOver;
import com.hatch.events.MessageReceived;
import com.hatch.inbox.TestcontainersConfiguration;
import com.hatch.inbox.messaging.MessagingConfig;
import com.hatch.inbox.tenancy.WorkspaceScope;
import com.hatch.inbox.tenancy.WorkspaceTenantResolver;
import java.time.Duration;
import java.time.Instant;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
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
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.JwtRequestPostProcessor;
import org.springframework.transaction.support.TransactionTemplate;
import tools.jackson.databind.json.JsonMapper;

// A bot hands a chat to the team as flow-engine does it, conversation.handed_over on RabbitMQ; what the agents see is
// read through the API. Each test has its own workspace.
@SpringBootTest
@AutoConfigureMockMvc
@Import(TestcontainersConfiguration.class)
@ExtendWith(OutputCaptureExtension.class)
class HandoverTests {

    private static final String PHONE_NUMBER_ID = "109876543210002";
    private static final String SAM = "15550003333";
    private static final Duration PATIENCE = Duration.ofSeconds(10);

    private final MockMvc mockMvc;
    private final JdbcTemplate jdbc;
    private final IncomingMessageService incomingMessages;
    private final RabbitTemplate rabbit;
    private final TeamChats teamChats;
    private final ContactRepository contacts;
    private final ConversationRepository conversations;
    private final TransactionTemplate transactions;
    private final AmqpAdmin rabbitAdmin;
    private final JsonMapper jsonMapper;
    private Queue takeovers;
    private Queue handBacks;
    private final UUID workspace = UUID.randomUUID();

    HandoverTests(@Autowired MockMvc mockMvc, @Autowired JdbcTemplate jdbc, @Autowired IncomingMessageService incomingMessages, @Autowired RabbitTemplate rabbit, @Autowired TeamChats teamChats, @Autowired ContactRepository contacts, @Autowired ConversationRepository conversations, @Autowired PlatformTransactionManager transactionManager, @Autowired AmqpAdmin rabbitAdmin, @Autowired JsonMapper jsonMapper) {
        this.mockMvc = mockMvc;
        this.jdbc = jdbc;
        this.incomingMessages = incomingMessages;
        this.rabbit = rabbit;
        this.teamChats = teamChats;
        this.contacts = contacts;
        this.conversations = conversations;
        this.transactions = new TransactionTemplate(transactionManager);
        this.rabbitAdmin = rabbitAdmin;
        this.jsonMapper = jsonMapper;
    }

    // Exclusive but not auto-delete: receive() unsubscribes after each message, which would delete an auto-delete queue
    @BeforeEach
    void listenForTheEnginesEvents() {
        takeovers = listenFor(ConversationTakenOver.ROUTING_KEY);
        handBacks = listenFor(ConversationHandedBack.ROUTING_KEY);
    }

    @AfterEach
    void stopListening() {
        rabbitAdmin.deleteQueue(takeovers.getName());
        rabbitAdmin.deleteQueue(handBacks.getName());
    }

    @Test
    void leavesANewChatToTheBots() throws Exception {
        conversationWithMessageFromSam();
        listConversations().andExpect(jsonPath("$[0].handledBy").value("BOT")).andExpect(jsonPath("$[0].handedOverBy").isEmpty());
    }

    @Test
    void marksAHandedOverChatAsTheTeamsWithTheBotAndItsNote() throws Exception {
        conversationWithMessageFromSam();
        handOver(Instant.now(), "Sam wants a person");
        await().atMost(PATIENCE).until(() -> "TEAM".equals(handledBy()));
        ResultActions list = listConversations();
        list.andExpect(jsonPath("$[0].handledBy").value("TEAM")).andExpect(jsonPath("$[0].handedOverBy").value("Help Bot"));
        list.andExpect(jsonPath("$[0].handoverNote").value("Sam wants a person")).andExpect(jsonPath("$[0].handedOverAt").isNotEmpty());
    }

    @Test
    void keepsTheNewerHandoverWhenAnOlderOneArrivesLate(CapturedOutput output) throws Exception {
        conversationWithMessageFromSam();
        Instant now = Instant.now();
        handOver(now, "second");
        await().atMost(PATIENCE).until(() -> "TEAM".equals(handledBy()));
        handOver(now.minusSeconds(5), "first");
        await().atMost(PATIENCE).until(() -> output.getOut().contains("Skipped handover of conversation"));
        listConversations().andExpect(jsonPath("$[0].handoverNote").value("second"));
    }

    @Test
    void waitsForTheCustomersMessageWhenTheHandoverOvertakesIt() {
        handOver(Instant.now(), "Sam wants a person");
        conversationWithMessageFromSam();
        await().atMost(PATIENCE).until(() -> "TEAM".equals(handledBy()));
    }

    @Test
    void takesOverAChatAndTellsTheEngine() throws Exception {
        conversationWithMessageFromSam();
        takeOver(conversationOfSam()).andExpect(status().isNoContent());
        listConversations().andExpect(jsonPath("$[0].handledBy").value("TEAM")).andExpect(jsonPath("$[0].takenOverBy").value("Ahmad")).andExpect(jsonPath("$[0].takenOverAt").isNotEmpty());
        ConversationTakenOver takenOver = next(takeovers, ConversationTakenOver.class);
        assertThat(takenOver.workspaceId()).isEqualTo(workspace);
        assertThat(takenOver.phoneNumberId()).isEqualTo(PHONE_NUMBER_ID);
        assertThat(takenOver.contactWaId()).isEqualTo(SAM);
        assertThat(takenOver.takenOverBy()).isEqualTo("Ahmad");
    }

    @Test
    void takingAChatTheTeamHasChangesNothing() throws Exception {
        conversationWithMessageFromSam();
        handOver(Instant.now(), "Sam wants a person");
        await().atMost(PATIENCE).until(() -> "TEAM".equals(handledBy()));
        takeOver(conversationOfSam()).andExpect(status().isNoContent());
        listConversations().andExpect(jsonPath("$[0].handedOverBy").value("Help Bot")).andExpect(jsonPath("$[0].takenOverBy").isEmpty());
        assertThat(rabbitAdmin.getQueueInfo(takeovers.getName()).getMessageCount()).isZero();
    }

    @Test
    void handsAChatBackToTheBotsAndTellsTheEngine() throws Exception {
        conversationWithMessageFromSam();
        handOver(Instant.now(), "Sam wants a person");
        await().atMost(PATIENCE).until(() -> "TEAM".equals(handledBy()));
        handBack(conversationOfSam()).andExpect(status().isNoContent());
        listConversations().andExpect(jsonPath("$[0].handledBy").value("BOT")).andExpect(jsonPath("$[0].handedOverBy").isEmpty()).andExpect(jsonPath("$[0].handoverNote").isEmpty());
        ConversationHandedBack handedBack = next(handBacks, ConversationHandedBack.class);
        assertThat(handedBack.contactWaId()).isEqualTo(SAM);
        assertThat(handedBack.handedBackBy()).isEqualTo("Ahmad");
    }

    @Test
    void takesOverAChatTheBotsHaveWhenAnAgentReplies() throws Exception {
        conversationWithMessageFromSam();
        String reply = "{\"id\": \"" + UUID.randomUUID() + "\", \"text\": \"I'll help you, Sam\"}";
        MockHttpServletRequestBuilder request = asAhmad(post("/api/inbox/conversations/{id}/messages", conversationOfSam()));
        mockMvc.perform(request.contentType(MediaType.APPLICATION_JSON).content(reply)).andExpect(status().isCreated());
        assertThat(handledBy()).isEqualTo("TEAM");
        assertThat(next(takeovers, ConversationTakenOver.class).takenOverBy()).isEqualTo("Ahmad");
    }

    @Test
    void takesOverAChatTheBotsHaveWhenAnAgentSendsATemplate() throws Exception {
        conversationWithMessageFromSam();
        String template = "{\"id\": \"" + UUID.randomUUID() + "\", \"name\": \"hello_world\", \"language\": \"en_US\", \"headerValues\": [], \"bodyValues\": [], \"text\": \"Hello there\"}";
        MockHttpServletRequestBuilder request = asAhmad(post("/api/inbox/conversations/{id}/templates", conversationOfSam()));
        mockMvc.perform(request.contentType(MediaType.APPLICATION_JSON).content(template)).andExpect(status().isCreated());
        assertThat(handledBy()).isEqualTo("TEAM");
        assertThat(next(takeovers, ConversationTakenOver.class).takenOverBy()).isEqualTo("Ahmad");
    }

    @Test
    void answers404WhenTakingOverAnUnknownChat() throws Exception {
        takeOver(UUID.randomUUID()).andExpect(status().isNotFound());
    }

    // As on staging: the bot's message and the handover reach the inbox together, on separate queues
    @Test
    void keepsTheHandoverWhenTheBotsMessageIsStoredAtTheSameTime() {
        conversationWithMessageFromSam();
        WorkspaceScope.run(workspace, () -> transactions.executeWithoutResult(status -> storeBotMessageWhileTheHandoverLands()));
        assertThat(handledBy()).isEqualTo("TEAM");
    }

    // Loads the conversation as BotMessages does, lets the handover commit on another thread, then moves the reply time
    private void storeBotMessageWhileTheHandoverLands() {
        Contact sam = contacts.findByWaId(SAM).orElseThrow();
        Conversation conversation = conversations.findByContactAndPhoneNumberId(sam, PHONE_NUMBER_ID).orElseThrow();
        CompletableFuture.runAsync(() -> WorkspaceScope.run(workspace, () -> teamChats.handedOver(handoverAt(Instant.now(), "Sam wants a person")))).join();
        conversation.replied(Instant.now());
    }

    private void handOver(Instant at, String note) {
        rabbit.convertAndSend(MessagingConfig.EVENTS_EXCHANGE, ConversationHandedOver.ROUTING_KEY, handoverAt(at, note));
    }

    private ConversationHandedOver handoverAt(Instant at, String note) {
        return new ConversationHandedOver(UUID.randomUUID(), workspace, at, PHONE_NUMBER_ID, SAM, UUID.randomUUID(), "Help Bot", note);
    }

    private ResultActions takeOver(UUID conversationId) throws Exception {
        return mockMvc.perform(asAhmad(post("/api/inbox/conversations/{id}/take-over", conversationId)));
    }

    private ResultActions handBack(UUID conversationId) throws Exception {
        return mockMvc.perform(asAhmad(post("/api/inbox/conversations/{id}/hand-back", conversationId)));
    }

    // Ahmad, signed in, in this test's workspace
    private MockHttpServletRequestBuilder asAhmad(MockHttpServletRequestBuilder request) {
        JwtRequestPostProcessor ahmad = jwt().jwt((token) -> token.subject("agent-1").claim("name", "Ahmad"));
        return request.with(ahmad).header(WorkspaceTenantResolver.WORKSPACE_HEADER, workspace);
    }

    private UUID conversationOfSam() {
        return jdbc.queryForObject("SELECT v.id FROM conversations v JOIN contacts c ON c.id = v.contact_id WHERE c.workspace_id = ? AND c.wa_id = ?", UUID.class, workspace, SAM);
    }

    private Queue listenFor(String routingKey) {
        Queue queue = new Queue("test." + routingKey + "." + UUID.randomUUID(), false, true, false);
        rabbitAdmin.declareQueue(queue);
        rabbitAdmin.declareBinding(BindingBuilder.bind(queue).to(new TopicExchange(MessagingConfig.EVENTS_EXCHANGE)).with(routingKey));
        return queue;
    }

    private <T> T next(Queue queue, Class<T> type) {
        Message message = rabbit.receive(queue.getName(), PATIENCE.toMillis());
        assertThat(message).as("an event on " + queue.getName()).isNotNull();
        return jsonMapper.readValue(message.getBody(), type);
    }

    private String handledBy() {
        return jdbc.queryForObject("SELECT max(v.handled_by) FROM conversations v JOIN contacts c ON c.id = v.contact_id WHERE c.workspace_id = ? AND c.wa_id = ?", String.class, workspace, SAM);
    }

    private void conversationWithMessageFromSam() {
        MessageReceived event = new MessageReceived(UUID.randomUUID(), workspace, Instant.now(), "wamid.TEST" + UUID.randomUUID(), PHONE_NUMBER_ID, SAM, "Sam", "text", "help", Instant.now().minusSeconds(1), null);
        WorkspaceScope.run(workspace, () -> incomingMessages.store(event));
    }

    private ResultActions listConversations() throws Exception {
        return mockMvc.perform(get("/api/inbox/conversations").with(jwt()).header(WorkspaceTenantResolver.WORKSPACE_HEADER, workspace));
    }
}
