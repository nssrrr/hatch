package com.hatch.inbox.conversation;

// The message is written for the person replying, because the frontend shows it
public class InvalidReplyException extends RuntimeException {

    InvalidReplyException(String reason) {
        super(reason);
    }
}
