package com.hatch.platform.team;

import java.util.UUID;

public class NotOnTeamException extends RuntimeException {

    NotOnTeamException(UUID userId, UUID workspaceId) {
        super("User " + userId + " isn't on the team of workspace " + workspaceId);
    }
}
