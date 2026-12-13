package com.hatch.connector.template;

// A template message.send that can't go to Meta as it is. The message says why, for the agent.
public class TemplateNotSendableException extends RuntimeException {

    TemplateNotSendableException(String message) {
        super(message);
    }
}
