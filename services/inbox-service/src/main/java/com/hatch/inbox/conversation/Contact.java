package com.hatch.inbox.conversation;

import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.util.UUID;
import org.hibernate.annotations.TenantId;

// Someone who messaged one of the workspace's numbers, known by their WhatsApp ID (their number, digits only)
@Entity
@Table(name = "contacts")
class Contact {

    @Id
    private UUID id;

    @TenantId
    private UUID workspaceId;

    private String waId;
    private String name;

    protected Contact() {
    }

    private Contact(String waId) {
        this.id = UUID.randomUUID();
        this.waId = waId;
    }

    static Contact withWaId(String waId) {
        return new Contact(waId);
    }

    // Each message carries the customer's current WhatsApp profile name, when Meta sends one
    void seenAs(String profileName) {
        if (profileName == null) return;
        this.name = profileName;
    }

    String getWaId() {
        return waId;
    }

    String getName() {
        return name;
    }
}
