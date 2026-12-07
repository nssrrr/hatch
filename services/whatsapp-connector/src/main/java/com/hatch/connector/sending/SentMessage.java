package com.hatch.connector.sending;

import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.Instant;
import java.util.UUID;
import org.hibernate.annotations.TenantId;

// A message Meta accepted from us: the sender's message ID and Meta's wamid for it
@Entity
@Table(name = "sent_messages")
class SentMessage {

    @Id
    private UUID messageId;

    @TenantId
    private UUID workspaceId;

    private String wamid;
    private Instant sentAt;

    protected SentMessage() {
    }

    private SentMessage(UUID messageId, String wamid) {
        this.messageId = messageId;
        this.wamid = wamid;
        this.sentAt = Instant.now();
    }

    static SentMessage acceptedByMeta(UUID messageId, String wamid) {
        return new SentMessage(messageId, wamid);
    }
}
