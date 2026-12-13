package com.hatch.inbox.conversation;

// A request for a page of messages that can't be answered as asked
public class InvalidPageException extends RuntimeException {

    InvalidPageException(String reason) {
        super(reason);
    }
}
