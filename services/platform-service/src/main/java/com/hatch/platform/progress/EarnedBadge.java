package com.hatch.platform.progress;

import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.Instant;
import java.util.UUID;
import org.hibernate.annotations.TenantId;

// A badge the workspace has earned. Never changed after it's saved.
@Entity
@Table(name = "badges")
class EarnedBadge {

    @Id
    private UUID id;

    @TenantId
    private UUID workspaceId;

    @Enumerated(EnumType.STRING)
    private Badge badge;

    private Instant earnedAt;

    protected EarnedBadge() {
    }

    EarnedBadge(Badge badge, Instant earnedAt) {
        this.id = UUID.randomUUID();
        this.badge = badge;
        this.earnedAt = earnedAt;
    }

    Badge badge() {
        return badge;
    }

    Instant earnedAt() {
        return earnedAt;
    }
}
