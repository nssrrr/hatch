package com.hatch.platform.team;

import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.Duration;
import java.time.Instant;
import java.util.UUID;
import org.hibernate.annotations.TenantId;

// An invite for one email address to join the workspace. Each new link replaces the last, so an address has one
// pending invite at most. Deleted once accepted or revoked.
@Entity
@Table(name = "workspace_invites")
class Invite {

    static final Duration VALID_FOR = Duration.ofDays(7);

    @Id
    private UUID id;

    @TenantId
    private UUID workspaceId;

    private String email;
    private String tokenHash;
    private UUID invitedBy;
    private Instant createdAt;
    private Instant expiresAt;

    protected Invite() {
    }

    private Invite(String email) {
        this.id = UUID.randomUUID();
        this.email = email;
    }

    // Lower-cased already, so the unique key and the check when accepting agree
    static Invite forEmail(String email) {
        return new Invite(email);
    }

    void issueLink(String tokenHash, UUID invitedBy, Instant now) {
        this.tokenHash = tokenHash;
        this.invitedBy = invitedBy;
        this.createdAt = now;
        this.expiresAt = now.plus(VALID_FOR);
    }

    boolean isExpired(Instant now) {
        return !now.isBefore(expiresAt);
    }

    boolean isFor(String signedInEmail) {
        return email.equalsIgnoreCase(signedInEmail);
    }

    UUID id() {
        return id;
    }

    String email() {
        return email;
    }

    UUID invitedBy() {
        return invitedBy;
    }

    Instant createdAt() {
        return createdAt;
    }

    Instant expiresAt() {
        return expiresAt;
    }
}
