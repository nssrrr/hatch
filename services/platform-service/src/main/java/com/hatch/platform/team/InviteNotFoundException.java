package com.hatch.platform.team;

import java.util.UUID;

// Never carries the token itself, so it can't end up in a log
public class InviteNotFoundException extends RuntimeException {

    InviteNotFoundException() {
        super("No invite matches the token that was sent");
    }

    InviteNotFoundException(UUID inviteId) {
        super("No invite " + inviteId + " in this workspace");
    }
}
