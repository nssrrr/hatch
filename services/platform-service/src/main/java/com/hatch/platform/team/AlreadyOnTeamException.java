package com.hatch.platform.team;

import java.util.UUID;

public class AlreadyOnTeamException extends RuntimeException {

    private final String email;

    AlreadyOnTeamException(String email, UUID workspaceId) {
        super("Someone with the invited email address is already a member of workspace " + workspaceId);
        this.email = email;
    }

    public String email() {
        return email;
    }
}
