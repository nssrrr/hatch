package com.hatch.platform.team;

import java.util.UUID;

public class InviteExpiredException extends RuntimeException {

    InviteExpiredException(UUID inviteId) {
        super("Invite " + inviteId + " has expired");
    }
}
