package com.hatch.inbox.conversation;

import static org.assertj.core.api.Assertions.assertThat;
import static org.awaitility.Awaitility.await;

import com.hatch.events.MessageReceived;
import com.hatch.inbox.TestcontainersConfiguration;
import com.hatch.inbox.messaging.MessagingConfig;
import com.hatch.inbox.tenancy.WorkspaceScope;
import java.time.Duration;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.springframework.amqp.core.Message;
import org.springframework.amqp.rabbit.core.RabbitTemplate;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.JdbcTemplate;

// Events go in through RabbitMQ, like the connector's; the checks read the tables directly (JdbcTemplate isn't filtered
// by workspace) or through the repositories inside a WorkspaceScope (which is).
@SpringBootTest
@Import(TestcontainersConfiguration.class)
@ExtendWith(OutputCaptureExtension.class)
class IncomingMessageTests {

    private static final String PHONE_NUMBER_ID = "109876543210001";
    private static final String SAM = "15550002222";
    private static final Duration PATIENCE = Duration.ofSeconds(10);

    private final RabbitTemplate rabbit;
    private final JdbcTemplate jdbc;
    private final ConversationRepository conversations;
    private final MessageRepository messages;

    IncomingMessageTests(@Autowired RabbitTemplate rabbit, @Autowired JdbcTemplate jdbc, @Autowired ConversationRepository conversations, @Autowired MessageRepository messages) {
        this.rabbit = rabbit;
        this.jdbc = jdbc;
        this.conversations = conversations;
        this.messages = messages;
    }

    @Test
    void storesAMessageWithItsContactAndConversationUnderItsWorkspace() {
        UUID ours = UUID.randomUUID();
        Instant sentAt = Instant.parse("2026-12-05T10:15:30Z");
        MessageReceived event = messageFrom(ours, SAM, sentAt);
        publishAndWait(event);
        Map<String, Object> stored = jdbc.queryForMap("SELECT m.workspace_id, m.direction, m.type, m.text, c.wa_id, c.name, v.phone_number_id FROM messages m JOIN conversations v ON v.id = m.conversation_id JOIN contacts c ON c.id = v.contact_id WHERE m.wamid = ?", event.wamid());
        Map<String, Object> expected = Map.of("workspace_id", ours, "direction", "INCOMING", "type", "text", "text", event.text(), "wa_id", SAM, "name", "Sam", "phone_number_id", PHONE_NUMBER_ID);
        assertThat(stored).containsAllEntriesOf(expected);
    }

    @Test
    void storesAMessageDeliveredTwiceOnce(CapturedOutput output) {
        MessageReceived event = messageFrom(UUID.randomUUID(), SAM, Instant.now());
        publishAndWait(event);
        publish(event);
        // A skipped duplicate changes nothing we could wait for, so the log line is the only sign it was handled
        await().atMost(PATIENCE).until(() -> output.getOut().contains("Skipped message " + event.wamid()));
        assertThat(messageCount(event.wamid())).isEqualTo(1);
    }

    @Test
    void keepsACustomersMessagesToOneNumberInOneConversation() {
        UUID ours = UUID.randomUUID();
        publishAndWait(messageFrom(ours, SAM, Instant.now()));
        publishAndWait(messageFrom(ours, SAM, Instant.now()));
        assertThat(jdbc.queryForObject("SELECT count(*) FROM conversations WHERE workspace_id = ?", Integer.class, ours)).isEqualTo(1);
        assertThat(jdbc.queryForObject("SELECT count(*) FROM messages WHERE workspace_id = ?", Integer.class, ours)).isEqualTo(2);
    }

    @Test
    void keepsTheNewestTimeWhenMessagesArriveOutOfOrder() {
        UUID ours = UUID.randomUUID();
        Instant newer = Instant.parse("2026-12-05T10:16:00Z");
        publishAndWait(messageFrom(ours, SAM, newer));
        publishAndWait(messageFrom(ours, SAM, newer.minusSeconds(30)));
        assertThat(lastIncomingAt(ours, SAM)).isEqualTo(newer);
    }

    @Test
    void showsAWorkspaceOnlyItsOwnConversations() {
        UUID ours = UUID.randomUUID();
        publishAndWait(messageFrom(ours, SAM, Instant.now()));
        WorkspaceScope.run(ours, () -> assertThat(conversations.findAll()).hasSize(1));
        WorkspaceScope.run(UUID.randomUUID(), () -> assertThat(conversations.findAll()).isEmpty());
        WorkspaceScope.run(UUID.randomUUID(), () -> assertThat(messages.findAll()).isEmpty());
    }

    @Test
    void makesTheSameCustomerMessagingTwoWorkspacesTwoContacts() {
        UUID first = UUID.randomUUID();
        UUID second = UUID.randomUUID();
        publishAndWait(messageFrom(first, SAM, Instant.now()));
        publishAndWait(messageFrom(second, SAM, Instant.now()));
        assertThat(jdbc.queryForObject("SELECT count(*) FROM contacts WHERE wa_id = ? AND workspace_id IN (?, ?)", Integer.class, SAM, first, second)).isEqualTo(2);
    }

    @Test
    void movesAnEventItCannotStoreToTheDeadLetterQueue() {
        MessageReceived withoutWorkspace = messageFrom(null, SAM, Instant.now());
        publish(withoutWorkspace);
        Message deadLetter = rabbit.receive(MessagingConfig.MESSAGE_RECEIVED_DEAD_LETTERS, PATIENCE.toMillis());
        assertThat(deadLetter).isNotNull();
        assertThat(new String(deadLetter.getBody())).contains(withoutWorkspace.wamid());
        assertThat(messageCount(withoutWorkspace.wamid())).isZero();
    }

    private void publish(MessageReceived event) {
        rabbit.convertAndSend(MessagingConfig.EVENTS_EXCHANGE, MessageReceived.ROUTING_KEY, event);
    }

    // The listener takes one event at a time, so waiting for each keeps the order the test publishes in
    private void publishAndWait(MessageReceived event) {
        publish(event);
        await().atMost(PATIENCE).until(() -> messageCount(event.wamid()) == 1);
    }

    private int messageCount(String wamid) {
        return jdbc.queryForObject("SELECT count(*) FROM messages WHERE wamid = ?", Integer.class, wamid);
    }

    private Instant lastIncomingAt(UUID workspaceId, String waId) {
        OffsetDateTime lastIncomingAt = jdbc.queryForObject("SELECT v.last_incoming_at FROM conversations v JOIN contacts c ON c.id = v.contact_id WHERE c.workspace_id = ? AND c.wa_id = ?", OffsetDateTime.class, workspaceId, waId);
        return lastIncomingAt.toInstant();
    }

    private static MessageReceived messageFrom(UUID workspaceId, String waId, Instant sentAt) {
        return new MessageReceived(UUID.randomUUID(), workspaceId, Instant.now(), "wamid.TEST" + UUID.randomUUID(), PHONE_NUMBER_ID, waId, "Sam", "text", "Do you have this in green?", sentAt, null);
    }
}
