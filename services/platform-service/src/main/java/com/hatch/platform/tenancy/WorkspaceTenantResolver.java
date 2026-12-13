package com.hatch.platform.tenancy;

import java.util.Map;
import java.util.UUID;
import org.hibernate.cfg.AvailableSettings;
import org.hibernate.context.spi.CurrentTenantIdentifierResolver;
import org.springframework.boot.hibernate.autoconfigure.HibernatePropertiesCustomizer;
import org.springframework.stereotype.Component;
import org.springframework.web.context.request.RequestContextHolder;
import org.springframework.web.context.request.ServletRequestAttributes;

// Tells Hibernate's @TenantId filter which workspace the current request is for. It comes from X-Workspace-Id, which only
// the gateway can send, and only after checking the user belongs to that workspace (see decisions.md). An event listener
// has no request, so it sets the workspace from the event with WorkspaceScope, which wins when set.
// Every entity with a @TenantId workspace_id is then filtered and stamped automatically: no query scopes it by hand.
@Component
public class WorkspaceTenantResolver implements CurrentTenantIdentifierResolver<UUID>, HibernatePropertiesCustomizer {

    public static final String WORKSPACE_HEADER = "X-Workspace-Id";

    // Outside a workspace request (/api/me, background work) the tenant is this ID, which matches no workspace: workspace data
    // reads as empty, and a workspace row written with it fails its foreign key instead of landing in someone else's workspace.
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
