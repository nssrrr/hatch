package com.hatch.inbox.conversation;

import com.hatch.events.MessageSend;
import com.hatch.inbox.live.ConversationChanged;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

// Files the bots' messages in their conversations, from the message.send flow-engine publishes, so the chat shows them
// as outgoing and sending. From there message.sent and message.status move their ticks exactly as they do for replies.
@Service
class BotMessages {

    private static final Logger log = LoggerFactory.getLogger(BotMessages.class);

    private final ContactRepository contacts;
    private final ConversationRepository conversations;
    private final MessageRepository messages;
    private final ApplicationEventPublisher changes;

    BotMessages(ContactRepository contacts, ConversationRepository conversations, MessageRepository messages, ApplicationEventPublisher changes) {
        this.contacts = contacts;
        this.conversations = conversations;
        this.messages = messages;
        this.changes = changes;
    }

    // Must run inside WorkspaceScope for the event's workspace. An agent's reply is skipped: ReplyService stored it before
    // publishing. Idempotent by message ID, which flow-engine keeps the same when it sends a message again.
    @Transactional
    void store(MessageSend event) {
        if (event.sender() != MessageSend.Sender.BOT) return;
        if (messages.existsById(event.messageId())) {
            log.info("Skipped bot message {}: already stored", event.messageId());
            return;
        }
        Conversation conversation = conversationOf(event);
        messages.save(Message.fromBot(conversation, event));
        conversation.replied(event.occurredAt());
        changes.publishEvent(new ConversationChanged(event.workspaceId(), conversation.getId()));
        log.info("Stored bot message {} in conversation {}", event.messageId(), conversation.getId());
    }

    // The bot answers the customer's message, but the two travel on separate queues, so the answer can get here first.
    // Throwing lets the listener's retry find the conversation a second later.
    private Conversation conversationOf(MessageSend event) {
        Contact contact = contacts.findByWaId(event.to()).orElseThrow(() -> new IllegalStateException("No contact " + event.to() + " in workspace " + event.workspaceId() + " for bot message " + event.messageId()));
        return conversations.findByContactAndPhoneNumberId(contact, event.phoneNumberId()).orElseThrow(() -> new IllegalStateException("No conversation with " + event.to() + " on phone number ID " + event.phoneNumberId() + " for bot message " + event.messageId()));
    }
}
