package com.hatch.inbox.conversation;

import com.hatch.events.MessageReceived;
import com.hatch.events.MessageSend;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.FetchType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.annotations.TenantId;
import org.hibernate.type.SqlTypes;

// One message in a conversation. text is null for media and other kinds the inbox doesn't show yet.
// sentAt is Meta's time, in whole seconds; storedAt breaks the tie between messages sent in the same second.
// Outgoing messages, an agent's reply or a bot's message, also have a status and a sender, and no wamid until Meta
// accepts them. A reply also says which agent sent it. A template an agent sent also says which template, in which
// language, and its text is the filled-in body.
@Entity
@Table(name = "messages")
class Message {

    enum Direction { INCOMING, OUTGOING }

    // In the order a reply moves through them. FAILED is the exception: see statusChanged.
    enum Status { SENDING, SENT, DELIVERED, READ, FAILED }

    // Who wrote an outgoing message. Null for the customer's own.
    enum Sender { AGENT, BOT }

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

    @Enumerated(EnumType.STRING)
    private Status status;

    private String failureReason;

    @Enumerated(EnumType.STRING)
    private Sender sender;

    private String sentBy;
    private String sentByName;
    private String templateName;
    private String templateLanguage;

    @JdbcTypeCode(SqlTypes.JSON)
    private List<String> choices;

    protected Message() {
    }

    private Message(UUID id, Conversation conversation, String wamid, Direction direction, String type, String text, Instant sentAt) {
        this.id = id;
        this.conversation = conversation;
        this.wamid = wamid;
        this.direction = direction;
        this.type = type;
        this.text = text;
        this.sentAt = sentAt;
        this.storedAt = Instant.now();
    }

    static Message incoming(Conversation conversation, MessageReceived event) {
        return new Message(UUID.randomUUID(), conversation, event.wamid(), Direction.INCOMING, event.type(), event.text(), event.sentAt());
    }

    // The browser picks the ID, so the same reply sent twice is one message
    static Message reply(UUID id, Conversation conversation, String text, Agent agent) {
        Message reply = new Message(id, conversation, null, Direction.OUTGOING, "text", text, Instant.now());
        reply.status = Status.SENDING;
        reply.sender = Sender.AGENT;
        reply.sentBy = agent.id();
        reply.sentByName = agent.name();
        return reply;
    }

    static Message template(UUID id, Conversation conversation, String text, String templateName, String templateLanguage, Agent agent) {
        Message message = reply(id, conversation, text, agent);
        message.type = "template";
        message.templateName = templateName;
        message.templateLanguage = templateLanguage;
        return message;
    }

    // flow-engine picks the ID, the same for a message sent again, so a redelivered message.send is one message. A
    // template keeps its name and language, so the chat can show it in full; an interactive message its choices' titles.
    static Message fromBot(Conversation conversation, MessageSend event) {
        Message message = new Message(event.messageId(), conversation, null, Direction.OUTGOING, event.type(), event.text(), event.occurredAt());
        message.status = Status.SENDING;
        message.sender = Sender.BOT;
        if (event.interactive() != null) message.choices = titlesOf(event.interactive());
        if (event.template() == null) return message;
        message.templateName = event.template().name();
        message.templateLanguage = event.template().language();
        return message;
    }

    private static List<String> titlesOf(MessageSend.Interactive interactive) {
        List<String> titles = new ArrayList<>();
        for (MessageSend.Interactive.Choice choice : interactive.choices()) titles.add(choice.title());
        return titles;
    }

    // Meta accepted it. Setting the same wamid again is harmless, and a status that already moved past SENT stays.
    void acceptedByMeta(String wamid) {
        this.wamid = wamid;
        if (status == Status.SENDING) status = Status.SENT;
    }

    // Statuses arrive twice and out of order, so a reply only ever moves forward. FAILED ends it, unless the customer
    // already has the message: then the failure came late, or was about something else.
    void statusChanged(Status newStatus, String reason) {
        if (direction != Direction.OUTGOING) throw new IllegalStateException("Message " + id + " is a customer's message, so it has no status to change to " + newStatus);
        if (status == Status.FAILED) return;
        if (newStatus == Status.FAILED) {
            failed(reason);
            return;
        }
        if (newStatus.compareTo(status) <= 0) return;
        status = newStatus;
    }

    private void failed(String reason) {
        if (status == Status.DELIVERED || status == Status.READ) return;
        status = Status.FAILED;
        failureReason = reason;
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

    Status getStatus() {
        return status;
    }

    String getFailureReason() {
        return failureReason;
    }

    Sender getSender() {
        return sender;
    }

    String getSentByName() {
        return sentByName;
    }

    String getTemplateName() {
        return templateName;
    }

    List<String> getChoices() {
        return choices;
    }

    String getTemplateLanguage() {
        return templateLanguage;
    }
}
