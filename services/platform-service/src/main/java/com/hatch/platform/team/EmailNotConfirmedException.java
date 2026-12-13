package com.hatch.platform.team;

import java.util.UUID;

// The signed-in account hasn't confirmed its email address, so matching it against the invite's would prove nothing.
// Keycloak only lets confirmed accounts sign in (018), but a session from before that keeps its tokens coming.
public class EmailNotConfirmedException extends RuntimeException {

    EmailNotConfirmedException(UUID inviteId) {
        super("Invite " + inviteId + " was opened by an account whose email address isn't confirmed");
    }
}
