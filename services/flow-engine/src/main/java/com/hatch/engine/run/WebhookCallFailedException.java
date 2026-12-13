package com.hatch.engine.run;

// A Webhook step's call that couldn't be made: the address isn't one Hatch calls, or its host can't be found. The run
// goes on by failure.
class WebhookCallFailedException extends RuntimeException {

    WebhookCallFailedException(String message) {
        super(message);
    }
}
