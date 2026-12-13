package com.hatch.inbox.conversation;

import com.hatch.events.MessageSend;
import com.hatch.inbox.live.ConversationChanged;
import com.hatch.inbox.messaging.MessagingConfig;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.amqp.rabbit.core.RabbitTemplate;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

// Templates sent from the inbox. Like a reply, stored as "sending" and published as message.send in one transaction, and
// ReplyService moves it on as Meta answers. Unlike a reply, it goes out whether or not the 24-hour window is open: an
// approved template is how a business writes to a customer who has gone quiet. The connector checks the template itself.
@Service
class TemplateSendService {

    private static final Logger log = LoggerFactory.getLogger(TemplateSendService.class);

    private final ConversationRepository conversations;
    private final MessageRepository messages;
    private final RabbitTemplate events;
    private final ApplicationEventPublisher changes;
    private final TeamChats teamChats;

    TemplateSendService(ConversationRepository conversations, MessageRepository messages, RabbitTemplate events, ApplicationEventPublisher changes, TeamChats teamChats) {
        this.conversations = conversations;
        this.messages = messages;
        this.events = events;
        this.changes = changes;
        this.teamChats = teamChats;
    }

    // A template with an ID that's already stored is a retry, so it's returned instead of sent again
    @Transactional
    MessageDto send(UUID conversationId, TemplateSendRequest request, Agent agent) {
        check(request);
        Optional<Message> alreadySent = messages.findById(request.id());
        if (alreadySent.isPresent()) return MessageDto.from(alreadySent.get());
        Conversation conversation = conversations.findById(conversationId).orElseThrow(() -> new ConversationNotFoundException(conversationId));
        Message message = messages.save(Message.template(request.id(), conversation, request.text(), request.name(), request.language(), agent));
        conversation.replied(message.getSentAt());
        teamChats.takeOver(conversation, agent, message.getSentAt());
        events.convertAndSend(MessagingConfig.EVENTS_EXCHANGE, MessageSend.ROUTING_KEY, sendRequestFor(message, conversation, request));
        changes.publishEvent(new ConversationChanged(conversation.getWorkspaceId(), conversationId));
        log.info("Queued template {} ({}) as message {} in conversation {}", request.name(), request.language(), message.getId(), conversationId);
        return MessageDto.from(message);
    }

    private static void check(TemplateSendRequest request) {
        if (request.id() == null) throw new InvalidReplyException("A template message needs an ID.");
        if (isBlank(request.name()) || isBlank(request.language())) throw new InvalidReplyException("Pick a template before sending.");
        if (hasBlank(request.headerValues()) || hasBlank(request.bodyValues())) throw new InvalidReplyException("Fill in every variable before sending.");
        if (isBlank(request.text())) throw new InvalidReplyException("A template message needs the text the customer will see.");
        if (request.text().length() > ReplyService.MAX_TEXT_LENGTH) throw new InvalidReplyException("A message can be at most " + ReplyService.MAX_TEXT_LENGTH + " characters.");
    }

    private static boolean isBlank(String text) {
        return text == null || text.isBlank();
    }

    private static boolean hasBlank(List<String> values) {
        if (values == null) return false;
        return values.stream().anyMatch(TemplateSendService::isBlank);
    }

    private static MessageSend sendRequestFor(Message message, Conversation conversation, TemplateSendRequest request) {
        MessageSend.Template template = new MessageSend.Template(request.name(), request.language(), valuesOf(request.headerValues()), valuesOf(request.bodyValues()));
        return new MessageSend(UUID.randomUUID(), conversation.getWorkspaceId(), Instant.now(), message.getId(), conversation.getPhoneNumberId(), conversation.getContact().getWaId(), message.getType(), message.getText(), MessageSend.Sender.AGENT, template, null);
    }

    private static List<String> valuesOf(List<String> values) {
        return values == null ? List.of() : values;
    }
}
