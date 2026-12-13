package com.hatch.inbox.conversation;

import com.hatch.events.ConversationHandedBack;
import com.hatch.events.ConversationHandedOver;
import com.hatch.events.ConversationTakenOver;
import com.hatch.inbox.messaging.MessagingConfig;
import com.hatch.inbox.live.ConversationChanged;
import java.time.Instant;
import java.util.UUID;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.amqp.rabbit.core.RabbitTemplate;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

// Who has a chat, bots or the team. A bot hands it over through flow-engine's conversation.handed_over, after the engine
// made its bots quiet. An agent takes it or hands it back here, and conversation.taken_over or conversation.handed_back
// tells the engine, whose own TeamChats follows them.
@Service
class TeamChats {

    private static final Logger log = LoggerFactory.getLogger(TeamChats.class);

    private final ContactRepository contacts;
    private final ConversationRepository conversations;
    private final RabbitTemplate events;
    private final ApplicationEventPublisher changes;

    TeamChats(ContactRepository contacts, ConversationRepository conversations, RabbitTemplate events, ApplicationEventPublisher changes) {
        this.contacts = contacts;
        this.conversations = conversations;
        this.events = events;
        this.changes = changes;
    }

    // Idempotent: taking a chat the team has publishes nothing
    @Transactional
    void takeOver(UUID conversationId, Agent agent) {
        takeOver(conversationOf(conversationId), agent, Instant.now());
    }

    // Must run inside the caller's transaction. A reply or template from an agent takes the chat too, so a bot and a person
    // don't talk over each other.
    void takeOver(Conversation conversation, Agent agent, Instant at) {
        if (!conversation.takenOver(agent.name(), at)) return;
        events.convertAndSend(MessagingConfig.EVENTS_EXCHANGE, ConversationTakenOver.ROUTING_KEY, new ConversationTakenOver(UUID.randomUUID(), conversation.getWorkspaceId(), at, conversation.getPhoneNumberId(), conversation.getContact().getWaId(), agent.name()));
        changes.publishEvent(new ConversationChanged(conversation.getWorkspaceId(), conversation.getId()));
        log.info("Conversation {} was taken over by {}", conversation.getId(), agent.id());
    }

    // Idempotent: handing back a chat the bots have publishes nothing
    @Transactional
    void handBack(UUID conversationId, Agent agent) {
        Conversation conversation = conversationOf(conversationId);
        Instant now = Instant.now();
        if (!conversation.handedBack(now)) return;
        events.convertAndSend(MessagingConfig.EVENTS_EXCHANGE, ConversationHandedBack.ROUTING_KEY, new ConversationHandedBack(UUID.randomUUID(), conversation.getWorkspaceId(), now, conversation.getPhoneNumberId(), conversation.getContact().getWaId(), agent.name()));
        changes.publishEvent(new ConversationChanged(conversation.getWorkspaceId(), conversationId));
        log.info("Conversation {} was handed back to the bots by {}", conversationId, agent.id());
    }

    // Must run inside WorkspaceScope for the event's workspace. Idempotent: a handover the conversation already has, or
    // an older one, changes nothing.
    @Transactional
    void handedOver(ConversationHandedOver event) {
        Conversation conversation = conversationOf(event);
        if (!conversation.handedOver(event.flowName(), event.note(), event.occurredAt())) {
            log.info("Skipped handover of conversation {}: it has this one or a newer change", conversation.getId());
            return;
        }
        changes.publishEvent(new ConversationChanged(event.workspaceId(), conversation.getId()));
        log.info("Conversation {} was handed to the team by flow {}", conversation.getId(), event.flowId());
    }

    private Conversation conversationOf(UUID conversationId) {
        return conversations.findById(conversationId).orElseThrow(() -> new ConversationNotFoundException(conversationId));
    }

    // The handover follows the customer's message, but the two travel on separate queues, so it can get here first.
    // Throwing lets the listener's retry find the conversation a second later, as for a bot's message.
    private Conversation conversationOf(ConversationHandedOver event) {
        Contact contact = contacts.findByWaId(event.contactWaId()).orElseThrow(() -> new IllegalStateException("No contact " + event.contactWaId() + " in workspace " + event.workspaceId() + " for handover " + event.eventId()));
        return conversations.findByContactAndPhoneNumberId(contact, event.phoneNumberId()).orElseThrow(() -> new IllegalStateException("No conversation with " + event.contactWaId() + " on phone number ID " + event.phoneNumberId() + " for handover " + event.eventId()));
    }
}
