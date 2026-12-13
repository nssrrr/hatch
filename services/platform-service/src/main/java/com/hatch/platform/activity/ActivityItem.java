package com.hatch.platform.activity;

import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.Instant;
import java.util.UUID;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.annotations.TenantId;
import org.hibernate.type.SqlTypes;

// One thing that happened in a workspace, for the dashboard's feed. Never changed after it's saved.
@Entity
@Table(name = "activity_items")
class ActivityItem {

    enum Kind { FLOW_PUBLISHED, FLOW_TURNED_OFF, NUMBER_CONNECTED, FIRST_MESSAGE, MESSAGES_MILESTONE, RUNS_MILESTONE, BADGE_EARNED, MEMBER_JOINED }

    @Id
    private UUID id;

    @TenantId
    private UUID workspaceId;

    @Enumerated(EnumType.STRING)
    private Kind kind;

    private Instant occurredAt;
    private String actorKeycloakId;
    private UUID flowId;

    // ActivityDetails as JSON
    @JdbcTypeCode(SqlTypes.JSON)
    private String details;

    private String dedupeKey;

    protected ActivityItem() {
    }

    ActivityItem(Kind kind, Instant occurredAt, String actorKeycloakId, UUID flowId, String details, String dedupeKey) {
        this.id = UUID.randomUUID();
        this.kind = kind;
        this.occurredAt = occurredAt;
        this.actorKeycloakId = actorKeycloakId;
        this.flowId = flowId;
        this.details = details;
        this.dedupeKey = dedupeKey;
    }
}
