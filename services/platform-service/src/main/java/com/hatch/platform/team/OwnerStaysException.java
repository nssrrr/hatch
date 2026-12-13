package com.hatch.platform.team;

import java.util.UUID;

// A workspace has exactly one owner, its creator, and no way to hand it over yet, so the owner can't leave or be removed
public class OwnerStaysException extends RuntimeException {

    OwnerStaysException(UUID workspaceId) {
        super("The owner of workspace " + workspaceId + " can't leave it or be removed");
    }
}
