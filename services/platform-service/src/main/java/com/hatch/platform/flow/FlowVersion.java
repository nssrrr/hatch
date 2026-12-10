package com.hatch.platform.flow;

import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.Instant;
import java.util.UUID;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.annotations.TenantId;
import org.hibernate.type.SqlTypes;

// A published copy of a flow's draft. Never changed after it's saved: it's exactly what flow.published sent to the engine.
@Entity
@Table(name = "flow_versions")
class FlowVersion {

    @Id
    private UUID id;

    @TenantId
    private UUID workspaceId;

    private UUID flowId;
    private int version;

    @JdbcTypeCode(SqlTypes.JSON)
    private String definition;

    private Instant publishedAt;
    private String publishedBy;

    protected FlowVersion() {
    }

    private FlowVersion(UUID flowId, int version, String definition, Instant publishedAt, String publishedBy) {
        this.id = UUID.randomUUID();
        this.flowId = flowId;
        this.version = version;
        this.definition = definition;
        this.publishedAt = publishedAt;
        this.publishedBy = publishedBy;
    }

    static FlowVersion of(Flow flow, int version, Instant publishedAt, String publishedBy) {
        return new FlowVersion(flow.getId(), version, flow.getDefinition(), publishedAt, publishedBy);
    }

    UUID getFlowId() {
        return flowId;
    }

    int getVersion() {
        return version;
    }

    String getDefinition() {
        return definition;
    }
}
