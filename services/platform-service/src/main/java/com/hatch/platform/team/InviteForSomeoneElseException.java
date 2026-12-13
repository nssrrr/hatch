package com.hatch.platform.team;

import java.util.UUID;

// The signed-in user's email isn't the one the invite was made for
public class InviteForSomeoneElseException extends RuntimeException {

    private final String invitedEmail;

    InviteForSomeoneElseException(UUID inviteId, String invitedEmail) {
        super("Invite " + inviteId + " is for another email address than the signed-in user's");
        this.invitedEmail = invitedEmail;
    }

    public String invitedEmail() {
        return invitedEmail;
    }
}
