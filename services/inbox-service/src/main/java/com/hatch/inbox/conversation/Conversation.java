package com.hatch.inbox.conversation;

import jakarta.persistence.Entity;
import jakarta.persistence.FetchType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;
import java.time.Duration;
import java.time.Instant;
import java.util.UUID;
import org.hibernate.annotations.TenantId;

// One chat between a contact and one of the workspace's numbers
@Entity
@Table(name = "conversations")
class Conversation {

    static final Duration REPLY_WINDOW = Duration.ofHours(24);

    @Id
    private UUID id;

    @TenantId
    private UUID workspaceId;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "contact_id")
    private Contact contact;

    private String phoneNumberId;
    private Instant lastMessageAt;
    private Instant lastIncomingAt;

    protected Conversation() {
    }

    private Conversation(Contact contact, String phoneNumberId) {
        this.id = UUID.randomUUID();
        this.contact = contact;
        this.phoneNumberId = phoneNumberId;
    }

    static Conversation start(Contact contact, String phoneNumberId) {
        return new Conversation(contact, phoneNumberId);
    }

    // Meta can deliver messages out of order, so these times only ever move forward
    void received(Instant sentAt) {
        this.lastMessageAt = later(lastMessageAt, sentAt);
        this.lastIncomingAt = later(lastIncomingAt, sentAt);
    }

    void replied(Instant sentAt) {
        this.lastMessageAt = later(lastMessageAt, sentAt);
    }

    // WhatsApp only allows free-form replies within 24 hours of the customer's last message. Null if they never wrote.
    Instant replyWindowClosesAt() {
        if (lastIncomingAt == null) return null;
        return lastIncomingAt.plus(REPLY_WINDOW);
    }

    boolean isOpenForRepliesAt(Instant now) {
        Instant closesAt = replyWindowClosesAt();
        if (closesAt == null) return false;
        return now.isBefore(closesAt);
    }

    private static Instant later(Instant current, Instant candidate) {
        if (current == null) return candidate;
        return candidate.isAfter(current) ? candidate : current;
    }

    UUID getId() {
        return id;
    }

    UUID getWorkspaceId() {
        return workspaceId;
    }

    Contact getContact() {
        return contact;
    }

    String getPhoneNumberId() {
        return phoneNumberId;
    }
}
