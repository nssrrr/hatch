package com.hatch.inbox.conversation;

import com.hatch.events.MessageReceived;
import com.hatch.inbox.live.ConversationChanged;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

// Files a customer's message under its contact and conversation, creating them on the first message
@Service
class IncomingMessageService {

    private static final Logger log = LoggerFactory.getLogger(IncomingMessageService.class);

    private final ContactRepository contacts;
    private final ConversationRepository conversations;
    private final MessageRepository messages;
    private final ApplicationEventPublisher changes;

    IncomingMessageService(ContactRepository contacts, ConversationRepository conversations, MessageRepository messages, ApplicationEventPublisher changes) {
        this.contacts = contacts;
        this.conversations = conversations;
        this.messages = messages;
        this.changes = changes;
    }

    // Must run inside WorkspaceScope for the event's workspace. Idempotent by wamid: RabbitMQ can redeliver an event, and
    // a webhook Meta sent twice can reach us as two events with the same wamid.
    @Transactional
    void store(MessageReceived event) {
        if (messages.existsByWamid(event.wamid())) {
            log.info("Skipped message {}: already stored", event.wamid());
            return;
        }
        Conversation conversation = conversationFor(contactFor(event), event);
        messages.save(Message.incoming(conversation, event));
        changes.publishEvent(new ConversationChanged(event.workspaceId(), conversation.getId()));
        log.info("Stored message {} in conversation {}", event.wamid(), conversation.getId());
    }

    private Contact contactFor(MessageReceived event) {
        Contact contact = contacts.findByWaId(event.contactWaId()).orElseGet(() -> Contact.withWaId(event.contactWaId()));
        contact.seenAs(event.contactName());
        return contacts.save(contact);
    }

    private Conversation conversationFor(Contact contact, MessageReceived event) {
        Conversation conversation = conversations.findByContactAndPhoneNumberId(contact, event.phoneNumberId()).orElseGet(() -> Conversation.start(contact, event.phoneNumberId()));
        conversation.received(event.sentAt());
        return conversations.save(conversation);
    }
}
