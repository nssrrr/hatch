package com.hatch.platform.team;

// An invite the app shouldn't send. The message is written for the user, because the Team card shows it.
public class InvalidInviteException extends RuntimeException {

    InvalidInviteException(String message) {
        super(message);
    }
}
