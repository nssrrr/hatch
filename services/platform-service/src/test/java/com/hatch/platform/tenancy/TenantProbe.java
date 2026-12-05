package com.hatch.platform.tenancy;

import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.util.UUID;
import org.hibernate.annotations.TenantId;

// Test-only workspace-scoped entity, shaped like every future one: a @TenantId workspace_id that Hibernate fills in and filters on
@Entity
@Table(name = "tenant_probes")
public class TenantProbe {

    @Id
    private UUID id;

    @TenantId
    private UUID workspaceId;

    private String label;

    protected TenantProbe() {
    }

    private TenantProbe(String label) {
        this.id = UUID.randomUUID();
        this.label = label;
    }

    static TenantProbe labelled(String label) {
        return new TenantProbe(label);
    }

    UUID getId() {
        return id;
    }

    UUID getWorkspaceId() {
        return workspaceId;
    }

    String getLabel() {
        return label;
    }
}
