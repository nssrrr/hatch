package com.hatch.connector.window;

import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.Duration;
import java.time.Instant;
import java.util.UUID;
import org.hibernate.annotations.TenantId;

// When a customer last wrote to one of the workspace's numbers. WhatsApp allows free-form replies for 24 hours after
// that; outside the window, only approved templates.
@Entity
@Table(name = "reply_windows")
class ReplyWindow {

    static final Duration LENGTH = Duration.ofHours(24);

    @Id
    private UUID id;

    @TenantId
    private UUID workspaceId;

    private String phoneNumberId;
    private String waId;
    private Instant lastIncomingAt;

    protected ReplyWindow() {
    }

    private ReplyWindow(String phoneNumberId, String waId, Instant lastIncomingAt) {
        this.id = UUID.randomUUID();
        this.phoneNumberId = phoneNumberId;
        this.waId = waId;
        this.lastIncomingAt = lastIncomingAt;
    }

    static ReplyWindow opened(String phoneNumberId, String waId, Instant sentAt) {
        return new ReplyWindow(phoneNumberId, waId, sentAt);
    }

    // Meta can deliver messages out of order, so the window only ever moves forward
    void customerWrote(Instant sentAt) {
        if (sentAt.isAfter(lastIncomingAt)) lastIncomingAt = sentAt;
    }

    boolean isOpenAt(Instant now) {
        return now.isBefore(lastIncomingAt.plus(LENGTH));
    }
}
