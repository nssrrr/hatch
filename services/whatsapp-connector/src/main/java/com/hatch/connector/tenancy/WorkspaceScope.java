package com.hatch.connector.tenancy;

import java.util.Objects;
import java.util.UUID;

// The current workspace for work that isn't a web request, like an event listener, which has no X-Workspace-Id header.
// Set explicitly, from the event, for the length of one piece of work, and gone afterwards: a ScopedValue can't leak
// into the next message the way a forgotten ThreadLocal could. Open the transaction inside the scope, not around it,
// because Hibernate asks for the workspace when the session opens. Same as inbox-service's.
public final class WorkspaceScope {

    private static final ScopedValue<UUID> CURRENT = ScopedValue.newInstance();

    private WorkspaceScope() {
    }

    public static void run(UUID workspaceId, Runnable work) {
        Objects.requireNonNull(workspaceId, "Can't run work in a workspace scope without a workspace ID");
        ScopedValue.where(CURRENT, workspaceId).run(work);
    }

    static boolean isSet() {
        return CURRENT.isBound();
    }

    static UUID current() {
        return CURRENT.get();
    }
}
