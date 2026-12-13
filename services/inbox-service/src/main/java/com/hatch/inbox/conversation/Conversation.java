package com.hatch.inbox.conversation;

import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.FetchType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;
import java.time.Duration;
import java.time.Instant;
import java.util.UUID;
import org.hibernate.annotations.DynamicUpdate;
import org.hibernate.annotations.TenantId;

// One chat between a contact and one of the workspace's numbers. A customer's message, the bot's answer and a handover
// arrive on separate queues and change the same conversation at the same moment. @DynamicUpdate writes only the
// columns each one changed, so none of them puts back another's old values (012's lost handover).
@Entity
@DynamicUpdate
@Table(name = "conversations")
class Conversation {

    static final Duration REPLY_WINDOW = Duration.ofHours(24);

    // Who answers the customer: bots, or a person from the business's team, in which case bots stay quiet
    enum HandledBy { BOT, TEAM }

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

    @Enumerated(EnumType.STRING)
    private HandledBy handledBy = HandledBy.BOT;

    private Instant handledByChangedAt;
    private String handedOverByFlow;
    private String handoverNote;
    private Instant handedOverAt;
    private String takenOverBy;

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

    // A bot handed the chat to the team. Returns false when the conversation already has this change or a newer one:
    // handovers and an agent's changes travel on different queues, so an older one can arrive late.
    boolean handedOver(String flowName, String note, Instant at) {
        if (handledByChangedAt != null && !at.isAfter(handledByChangedAt)) return false;
        this.handledBy = HandledBy.TEAM;
        this.handledByChangedAt = at;
        this.handedOverByFlow = flowName;
        this.handoverNote = note;
        this.handedOverAt = at;
        this.takenOverBy = null;
        return true;
    }

    // An agent took the chat, with the button or by replying while bots had it. Returns false when the team has it already,
    // so taking it again publishes nothing.
    boolean takenOver(String agentName, Instant at) {
        if (handledBy == HandledBy.TEAM) return false;
        this.handledBy = HandledBy.TEAM;
        this.handledByChangedAt = at;
        this.takenOverBy = agentName;
        forgetHandover();
        return true;
    }

    // An agent gave the chat back to the bots. Returns false when the bots have it already.
    boolean handedBack(Instant at) {
        if (handledBy == HandledBy.BOT) return false;
        this.handledBy = HandledBy.BOT;
        this.handledByChangedAt = at;
        this.takenOverBy = null;
        forgetHandover();
        return true;
    }

    private void forgetHandover() {
        this.handedOverByFlow = null;
        this.handoverNote = null;
        this.handedOverAt = null;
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

    HandledBy getHandledBy() {
        return handledBy;
    }

    String getHandedOverByFlow() {
        return handedOverByFlow;
    }

    String getHandoverNote() {
        return handoverNote;
    }

    Instant getHandedOverAt() {
        return handedOverAt;
    }

    String getTakenOverBy() {
        return takenOverBy;
    }

    Instant getTakenOverAt() {
        return takenOverBy == null ? null : handledByChangedAt;
    }
}
