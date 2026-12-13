package com.hatch.inbox.conversation;

import static org.assertj.core.api.Assertions.assertThat;
import static org.awaitility.Awaitility.await;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.jwt;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;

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
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.springframework.amqp.core.Message;
import org.springframework.amqp.rabbit.core.RabbitTemplate;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;

// The bot's messages come in as flow-engine sends them, message.send on RabbitMQ; what the inbox shows is read through the
// API. The customer's message that starts the chat goes in the way its listener stores it. Each test has its own workspace.
@SpringBootTest
@AutoConfigureMockMvc
@Import(TestcontainersConfiguration.class)
@ExtendWith(OutputCaptureExtension.class)
class BotMessageTests {

    private static final String PHONE_NUMBER_ID = "109876543210001";
    private static final String SAM = "15550002222";
    private static final Duration PATIENCE = Duration.ofSeconds(10);

    private final MockMvc mockMvc;
    private final JdbcTemplate jdbc;
    private final IncomingMessageService incomingMessages;
    private final RabbitTemplate rabbit;
    private final UUID workspace = UUID.randomUUID();

    BotMessageTests(@Autowired MockMvc mockMvc, @Autowired JdbcTemplate jdbc, @Autowired IncomingMessageService incomingMessages, @Autowired RabbitTemplate rabbit) {
        this.mockMvc = mockMvc;
        this.jdbc = jdbc;
        this.incomingMessages = incomingMessages;
        this.rabbit = rabbit;
    }

    @Test
    void showsTheBotsAnswerUnderTheCustomersMessage() throws Exception {
        UUID conversation = conversationWithMessageFromSam();
        UUID answer = sendFromBot("Hi Sam! We're open 8 to 6.");
        await().atMost(PATIENCE).until(() -> isStored(answer));
        ResultActions history = listMessages(conversation);
        history.andExpect(jsonPath("$[1].id").value(answer.toString())).andExpect(jsonPath("$[1].direction").value("OUTGOING"));
        history.andExpect(jsonPath("$[1].text").value("Hi Sam! We're open 8 to 6.")).andExpect(jsonPath("$[1].sender").value("BOT"));
        history.andExpect(jsonPath("$[1].status").value("SENDING")).andExpect(jsonPath("$[1].sentByName").isEmpty());
    }

    @Test
    void showsTheBotsTemplateWithItsNameAndLanguage() throws Exception {
        UUID conversation = conversationWithMessageFromSam();
        MessageSend.Template orderReady = new MessageSend.Template("order_ready", "en_US", List.of(), List.of("Sam", "#2001"));
        MessageSend template = new MessageSend(UUID.randomUUID(), workspace, Instant.now(), UUID.randomUUID(), PHONE_NUMBER_ID, SAM, "template", "Hi Sam, your order #2001 is ready", MessageSend.Sender.BOT, orderReady, null);
        send(template);
        await().atMost(PATIENCE).until(() -> isStored(template.messageId()));
        ResultActions history = listMessages(conversation);
        history.andExpect(jsonPath("$[1].type").value("template")).andExpect(jsonPath("$[1].text").value("Hi Sam, your order #2001 is ready")).andExpect(jsonPath("$[1].sender").value("BOT"));
        history.andExpect(jsonPath("$[1].templateName").value("order_ready")).andExpect(jsonPath("$[1].templateLanguage").value("en_US"));
    }

    @Test
    void showsTheBotsButtonsUnderItsMessage() throws Exception {
        UUID conversation = conversationWithMessageFromSam();
        List<MessageSend.Interactive.Choice> choices = List.of(new MessageSend.Interactive.Choice("b1:pickup", "Pick up", null), new MessageSend.Interactive.Choice("b1:delivery", "Delivery", null));
        MessageSend buttons = new MessageSend(UUID.randomUUID(), workspace, Instant.now(), UUID.randomUUID(), PHONE_NUMBER_ID, SAM, "interactive", "Pick up or delivery?", MessageSend.Sender.BOT, null, new MessageSend.Interactive("buttons", null, choices));
        send(buttons);
        await().atMost(PATIENCE).until(() -> isStored(buttons.messageId()));
        ResultActions history = listMessages(conversation);
        history.andExpect(jsonPath("$[1].type").value("interactive")).andExpect(jsonPath("$[1].text").value("Pick up or delivery?"));
        history.andExpect(jsonPath("$[1].choices[0]").value("Pick up")).andExpect(jsonPath("$[1].choices[1]").value("Delivery"));
    }

    @Test
    void showsTheBotsAnswerAsTheChatsLastMessage() throws Exception {
        conversationWithMessageFromSam();
        UUID answer = sendFromBot("Hi Sam!");
        await().atMost(PATIENCE).until(() -> isStored(answer));
        listConversations().andExpect(jsonPath("$[0].lastMessage.id").value(answer.toString())).andExpect(jsonPath("$[0].lastMessage.sender").value("BOT"));
    }

    @Test
    void leavesAnAgentsReplyToTheReplyItself() {
        conversationWithMessageFromSam();
        UUID agentsReply = UUID.randomUUID();
        send(message(agentsReply, "Yes, in green too!", MessageSend.Sender.AGENT));
        // One consumer takes the queue in order, so once the bot's message is in, the agent's has been handled
        UUID answer = sendFromBot("Hi Sam!");
        await().atMost(PATIENCE).until(() -> isStored(answer));
        assertThat(isStored(agentsReply)).isFalse();
    }

    @Test
    void storesABotMessageDeliveredTwiceOnce(CapturedOutput output) {
        conversationWithMessageFromSam();
        MessageSend answer = message(UUID.randomUUID(), "Hi Sam!", MessageSend.Sender.BOT);
        send(answer);
        send(answer);
        await().atMost(PATIENCE).until(() -> output.getOut().contains("Skipped bot message " + answer.messageId() + ": already stored"));
        assertThat(jdbc.queryForObject("SELECT count(*) FROM messages WHERE id = ?", Integer.class, answer.messageId())).isEqualTo(1);
    }

    @Test
    void waitsForTheCustomersMessageWhenTheAnswerOvertakesIt() {
        UUID answer = sendFromBot("Hi Sam!");
        conversationWithMessageFromSam();
        await().atMost(PATIENCE).until(() -> isStored(answer));
    }

    @Test
    void movesTheTicksOfABotMessageLikeAReply() {
        conversationWithMessageFromSam();
        UUID answer = sendFromBot("Hi Sam!");
        await().atMost(PATIENCE).until(() -> isStored(answer));
        rabbit.convertAndSend(MessagingConfig.EVENTS_EXCHANGE, MessageSent.ROUTING_KEY, new MessageSent(UUID.randomUUID(), workspace, Instant.now(), answer, "wamid.TEST" + answer));
        rabbit.convertAndSend(MessagingConfig.EVENTS_EXCHANGE, MessageStatus.ROUTING_KEY, new MessageStatus(UUID.randomUUID(), workspace, Instant.now(), answer, "wamid.TEST" + answer, MessageStatus.Status.READ, null, Instant.now()));
        await().atMost(PATIENCE).until(() -> "READ".equals(jdbc.queryForObject("SELECT status FROM messages WHERE id = ?", String.class, answer)));
    }

    @Test
    void movesABotMessageWhoseChatNeverArrivesToTheDeadLetterQueue() {
        UUID answer = sendFromBot("Hi nobody!");
        Message deadLetter = rabbit.receive(MessagingConfig.MESSAGE_SEND_DEAD_LETTERS, PATIENCE.toMillis());
        assertThat(deadLetter).isNotNull();
        assertThat(new String(deadLetter.getBody())).contains(answer.toString());
    }

    private UUID sendFromBot(String text) {
        MessageSend answer = message(UUID.randomUUID(), text, MessageSend.Sender.BOT);
        send(answer);
        return answer.messageId();
    }

    private void send(MessageSend event) {
        rabbit.convertAndSend(MessagingConfig.EVENTS_EXCHANGE, MessageSend.ROUTING_KEY, event);
    }

    private MessageSend message(UUID messageId, String text, MessageSend.Sender sender) {
        return new MessageSend(UUID.randomUUID(), workspace, Instant.now(), messageId, PHONE_NUMBER_ID, SAM, "text", text, sender, null, null);
    }

    private boolean isStored(UUID messageId) {
        return jdbc.queryForObject("SELECT count(*) FROM messages WHERE id = ?", Integer.class, messageId) == 1;
    }

    private UUID conversationWithMessageFromSam() {
        MessageReceived event = new MessageReceived(UUID.randomUUID(), workspace, Instant.now(), "wamid.TEST" + UUID.randomUUID(), PHONE_NUMBER_ID, SAM, "Sam", "text", "hi", Instant.now().minusSeconds(1), null);
        WorkspaceScope.run(workspace, () -> incomingMessages.store(event));
        return jdbc.queryForObject("SELECT v.id FROM conversations v JOIN contacts c ON c.id = v.contact_id WHERE c.workspace_id = ? AND c.wa_id = ?", UUID.class, workspace, SAM);
    }

    private ResultActions listMessages(UUID conversationId) throws Exception {
        return mockMvc.perform(get("/api/inbox/conversations/{id}/messages", conversationId).with(jwt()).header(WorkspaceTenantResolver.WORKSPACE_HEADER, workspace));
    }

    private ResultActions listConversations() throws Exception {
        return mockMvc.perform(get("/api/inbox/conversations").with(jwt()).header(WorkspaceTenantResolver.WORKSPACE_HEADER, workspace));
    }
}
