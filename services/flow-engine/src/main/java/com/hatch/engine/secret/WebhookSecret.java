package com.hatch.engine.secret;

import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.Instant;
import java.util.UUID;
import org.hibernate.annotations.TenantId;

// A workspace's secret for signing its Webhook calls, encrypted (SecretCipher). createdAt is when the workspace first
// had one; rotatedAt, when it was last replaced.
@Entity
@Table(name = "webhook_secrets")
class WebhookSecret {

    @Id
    private UUID id;

    @TenantId
    private UUID workspaceId;

    private String secretEncrypted;
    private Instant createdAt;
    private Instant rotatedAt;

    protected WebhookSecret() {
    }

    private WebhookSecret(String secretEncrypted) {
        this.id = UUID.randomUUID();
        this.secretEncrypted = secretEncrypted;
        this.createdAt = Instant.now();
    }

    static WebhookSecret of(String secretEncrypted) {
        return new WebhookSecret(secretEncrypted);
    }

    void replace(String secretEncrypted) {
        this.secretEncrypted = secretEncrypted;
        this.rotatedAt = Instant.now();
    }

    String secretEncrypted() {
        return secretEncrypted;
    }

    // When the secret in use was made: its first making, or its last rotation
    Instant madeAt() {
        return rotatedAt == null ? createdAt : rotatedAt;
    }
}
