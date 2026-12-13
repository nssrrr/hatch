package com.hatch.platform.workspace;

import java.util.UUID;

public class NotWorkspaceOwnerException extends RuntimeException {

    NotWorkspaceOwnerException(String keycloakId, UUID workspaceId) {
        super("User " + keycloakId + " isn't the owner of workspace " + workspaceId);
    }
}
