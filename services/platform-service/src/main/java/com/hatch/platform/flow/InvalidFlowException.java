package com.hatch.platform.flow;

// A request the builder shouldn't send. The message is written for the user, because the builder shows it.
public class InvalidFlowException extends RuntimeException {

    InvalidFlowException(String message) {
        super(message);
    }
}
