package com.hatch.engine.pause;

import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.Instant;
import java.util.UUID;
import org.hibernate.annotations.TenantId;

// Whether bots are quiet in the chat between a contact and one of the workspace's numbers, because a person from the
// team has it
@Entity
@Table(name = "paused_conversations")
class PausedConversation {

    @Id
    private UUID id;

    @TenantId
    private UUID workspaceId;

    private String phoneNumberId;
    private String contactWaId;
    private boolean paused;
    private Instant changedAt;

    protected PausedConversation() {
    }

    private PausedConversation(String phoneNumberId, String contactWaId) {
        this.id = UUID.randomUUID();
        this.phoneNumberId = phoneNumberId;
        this.contactWaId = contactWaId;
    }

    static PausedConversation of(String phoneNumberId, String contactWaId) {
        return new PausedConversation(phoneNumberId, contactWaId);
    }

    // Takeovers and hand backs come on separate queues, so one can overtake the other: only a newer change counts.
    // Returns false for a change the chat already has, or an older one.
    boolean change(boolean paused, Instant at) {
        if (changedAt != null && !at.isAfter(changedAt)) return false;
        this.paused = paused;
        this.changedAt = at;
        return true;
    }

    boolean isPaused() {
        return paused;
    }
}
