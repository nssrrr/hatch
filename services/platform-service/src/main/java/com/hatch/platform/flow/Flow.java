package com.hatch.platform.flow;

import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.Instant;
import java.util.UUID;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.annotations.TenantId;
import org.hibernate.type.SqlTypes;

// A bot as the business designs it. definition is the draft as JSON (FlowDefinition's shape), turned into records by
// FlowService. Editing always changes the draft; publishing copies it into a FlowVersion. liveVersion is null while it's off.
@Entity
@Table(name = "flows")
class Flow {

    @Id
    private UUID id;

    @TenantId
    private UUID workspaceId;

    private String name;

    @JdbcTypeCode(SqlTypes.JSON)
    private String definition;

    private Integer liveVersion;
    private Instant createdAt;
    private Instant updatedAt;

    protected Flow() {
    }

    private Flow(String name, String definition, Instant now) {
        this.id = UUID.randomUUID();
        this.name = name;
        this.definition = definition;
        this.createdAt = now;
        this.updatedAt = now;
    }

    static Flow hatch(String name, String definition, Instant now) {
        return new Flow(name, definition, now);
    }

    void saveDraft(String name, String definition, Instant now) {
        this.name = name;
        this.definition = definition;
        this.updatedAt = now;
    }

    void wentLive(int version) {
        this.liveVersion = version;
    }

    void turnedOff() {
        this.liveVersion = null;
    }

    UUID getId() {
        return id;
    }

    UUID getWorkspaceId() {
        return workspaceId;
    }

    String getName() {
        return name;
    }

    String getDefinition() {
        return definition;
    }

    Integer getLiveVersion() {
        return liveVersion;
    }

    Instant getUpdatedAt() {
        return updatedAt;
    }
}
