package com.hatch.connector.tenancy;

import java.util.Map;
import java.util.UUID;
import org.hibernate.cfg.AvailableSettings;
import org.hibernate.context.spi.CurrentTenantIdentifierResolver;
import org.springframework.boot.hibernate.autoconfigure.HibernatePropertiesCustomizer;
import org.springframework.stereotype.Component;
import org.springframework.web.context.request.RequestContextHolder;
import org.springframework.web.context.request.ServletRequestAttributes;

// Tells Hibernate's @TenantId filter which workspace the current work is for. Every entity with a @TenantId workspace_id
// is then filtered and stamped automatically: no query scopes it by hand. Two sources, in this order:
// - WorkspaceScope, which event listeners set from the event they're handling;
// - X-Workspace-Id, which only the gateway can send, and only after checking the user belongs to that workspace.
// Same as inbox-service's. Webhooks don't come through here: NumberOwners finds their workspace from the phone number ID.
@Component
public class WorkspaceTenantResolver implements CurrentTenantIdentifierResolver<UUID>, HibernatePropertiesCustomizer {

    public static final String WORKSPACE_HEADER = "X-Workspace-Id";

    // Outside a workspace request the tenant is this ID, which matches no workspace: workspace data reads as empty.
    // Workspaces live in platform-service, so there's no foreign key here; each table has a check that refuses this ID instead.
    public static final UUID NO_WORKSPACE = new UUID(0, 0);

    @Override
    public UUID resolveCurrentTenantIdentifier() {
        if (WorkspaceScope.isSet()) return WorkspaceScope.current();
        String header = currentWorkspaceHeader();
        if (header == null) return NO_WORKSPACE;
        return UUID.fromString(header);
    }

    @Override
    public boolean validateExistingCurrentSessions() {
        return false;
    }

    @Override
    public void customize(Map<String, Object> hibernateProperties) {
        hibernateProperties.put(AvailableSettings.MULTI_TENANT_IDENTIFIER_RESOLVER, this);
    }

    private static String currentWorkspaceHeader() {
        if (!(RequestContextHolder.getRequestAttributes() instanceof ServletRequestAttributes request)) return null;
        return request.getRequest().getHeader(WORKSPACE_HEADER);
    }
}
