package com.hatch.engine.flow;

import com.hatch.events.FlowPublished;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.Instant;
import java.util.UUID;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.annotations.TenantId;
import org.hibernate.type.SqlTypes;

// The engine's copy of one published version of a flow. The definition never changes; only whether it's live does.
@Entity
@Table(name = "flow_versions")
class FlowVersion {

    @Id
    private UUID id;

    @TenantId
    private UUID workspaceId;

    private UUID flowId;
    private int version;
    private String name;

    @JdbcTypeCode(SqlTypes.JSON)
    private String definition;

    private Instant publishedAt;
    private boolean live;

    protected FlowVersion() {
    }

    private FlowVersion(FlowPublished event, String definition, boolean live) {
        this.id = UUID.randomUUID();
        this.flowId = event.flowId();
        this.version = event.version();
        this.name = event.name();
        this.definition = definition;
        this.publishedAt = event.occurredAt();
        this.live = live;
    }

    static FlowVersion published(FlowPublished event, String definition, boolean live) {
        return new FlowVersion(event, definition, live);
    }

    void turnOff() {
        this.live = false;
    }

    int getVersion() {
        return version;
    }

    UUID getFlowId() {
        return flowId;
    }

    String getName() {
        return name;
    }

    String getDefinition() {
        return definition;
    }
}
