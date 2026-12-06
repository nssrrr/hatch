package com.hatch.inbox.conversation;

import com.hatch.events.MessageReceived;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.FetchType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;
import java.time.Instant;
import java.util.UUID;
import org.hibernate.annotations.TenantId;

// One message in a conversation. text is null for anything but a text message.
// sentAt is Meta's time, in whole seconds; storedAt breaks the tie between messages sent in the same second.
@Entity
@Table(name = "messages")
class Message {

    enum Direction { INCOMING, OUTGOING }

    @Id
    private UUID id;

    @TenantId
    private UUID workspaceId;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "conversation_id")
    private Conversation conversation;

    private String wamid;

    @Enumerated(EnumType.STRING)
    private Direction direction;

    private String type;
    private String text;
    private Instant sentAt;
    private Instant storedAt;

    protected Message() {
    }

    private Message(Conversation conversation, String wamid, Direction direction, String type, String text, Instant sentAt) {
        this.id = UUID.randomUUID();
        this.conversation = conversation;
        this.wamid = wamid;
        this.direction = direction;
        this.type = type;
        this.text = text;
        this.sentAt = sentAt;
        this.storedAt = Instant.now();
    }

    static Message incoming(Conversation conversation, MessageReceived event) {
        return new Message(conversation, event.wamid(), Direction.INCOMING, event.type(), event.text(), event.sentAt());
    }

    UUID getId() {
        return id;
    }

    Conversation getConversation() {
        return conversation;
    }

    Direction getDirection() {
        return direction;
    }

    String getType() {
        return type;
    }

    String getText() {
        return text;
    }

    Instant getSentAt() {
        return sentAt;
    }
}
