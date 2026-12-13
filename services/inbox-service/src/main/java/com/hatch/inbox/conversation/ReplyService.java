package com.hatch.inbox.conversation;

import com.hatch.events.MessageSend;
import com.hatch.events.MessageSent;
import com.hatch.events.MessageStatus;
import com.hatch.inbox.live.ConversationChanged;
import com.hatch.inbox.messaging.MessagingConfig;
import java.time.Instant;
import java.util.Optional;
import java.util.UUID;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.amqp.rabbit.core.RabbitTemplate;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

// Replies from the inbox. The inbox stores a reply as "sending" and asks the connector to send it with message.send;
// the connector answers with message.sent once Meta accepted it, and message.status as it's delivered, read or fails.
// markSent and statusChanged move a bot's message the same way: BotMessages stores those as sending too.
@Service
class ReplyService {

    private static final Logger log = LoggerFactory.getLogger(ReplyService.class);

    // WhatsApp's limit for a text message
    static final int MAX_TEXT_LENGTH = 4096;

    private final ConversationRepository conversations;
    private final MessageRepository messages;
    private final RabbitTemplate events;
    private final ApplicationEventPublisher changes;
    private final TeamChats teamChats;

    ReplyService(ConversationRepository conversations, MessageRepository messages, RabbitTemplate events, ApplicationEventPublisher changes, TeamChats teamChats) {
        this.conversations = conversations;
        this.messages = messages;
        this.events = events;
        this.changes = changes;
        this.teamChats = teamChats;
    }

    // Stores the reply and publishes message.send in one transaction: if the event can't be published, nothing is stored
    // and the request fails. A reply with an ID that's already stored is a retry, so it's returned instead of sent again.
    @Transactional
    MessageDto send(UUID conversationId, ReplyRequest request, Agent agent) {
        check(request);
        Optional<Message> alreadySent = messages.findById(request.id());
        if (alreadySent.isPresent()) return MessageDto.from(alreadySent.get());
        Conversation conversation = conversations.findById(conversationId).orElseThrow(() -> new ConversationNotFoundException(conversationId));
        if (!conversation.isOpenForRepliesAt(Instant.now())) throw new ReplyWindowClosedException(conversationId);
        Message reply = messages.save(Message.reply(request.id(), conversation, request.text(), agent));
        conversation.replied(reply.getSentAt());
        teamChats.takeOver(conversation, agent, reply.getSentAt());
        events.convertAndSend(MessagingConfig.EVENTS_EXCHANGE, MessageSend.ROUTING_KEY, sendRequestFor(reply, conversation));
        changes.publishEvent(new ConversationChanged(conversation.getWorkspaceId(), conversationId));
        log.info("Queued reply {} in conversation {}", reply.getId(), conversationId);
        return MessageDto.from(reply);
    }

    // Must run inside WorkspaceScope for the event's workspace. A redelivered event sets the same wamid again.
    // message.send goes out just before the reply commits, so message.sent could, rarely, arrive first: throwing lets the
    // listener's retry find it a second later. A reply that's still missing after the retries is a real error.
    @Transactional
    void markSent(MessageSent event) {
        Message reply = messages.findById(event.messageId()).orElseThrow(() -> new IllegalStateException("No reply " + event.messageId() + " in workspace " + event.workspaceId() + " for message.sent " + event.wamid()));
        reply.acceptedByMeta(event.wamid());
        changes.publishEvent(new ConversationChanged(event.workspaceId(), reply.getConversation().getId()));
        log.info("Reply {} accepted by Meta as {}", reply.getId(), event.wamid());
    }

    // Must run inside WorkspaceScope for the event's workspace. A refusal can come straight after message.send, before the
    // reply commits: as with markSent, the listener's retry finds it a second later.
    @Transactional
    void statusChanged(MessageStatus event) {
        Message reply = messages.findById(event.messageId()).orElseThrow(() -> new IllegalStateException("No reply " + event.messageId() + " in workspace " + event.workspaceId() + " for message.status " + event.status()));
        reply.statusChanged(Message.Status.valueOf(event.status().name()), event.reason());
        changes.publishEvent(new ConversationChanged(event.workspaceId(), reply.getConversation().getId()));
        log.info("Reply {} got status {} and is now {}", reply.getId(), event.status(), reply.getStatus());
    }

    private static void check(ReplyRequest request) {
        if (request.id() == null) throw new InvalidReplyException("A reply needs an ID.");
        if (request.text() == null || request.text().isBlank()) throw new InvalidReplyException("Type a message before sending.");
        if (request.text().length() > MAX_TEXT_LENGTH) throw new InvalidReplyException("A message can be at most " + MAX_TEXT_LENGTH + " characters.");
    }

    private static MessageSend sendRequestFor(Message reply, Conversation conversation) {
        return new MessageSend(UUID.randomUUID(), conversation.getWorkspaceId(), Instant.now(), reply.getId(), conversation.getPhoneNumberId(), conversation.getContact().getWaId(), reply.getType(), reply.getText(), MessageSend.Sender.AGENT, null, null);
    }
}
