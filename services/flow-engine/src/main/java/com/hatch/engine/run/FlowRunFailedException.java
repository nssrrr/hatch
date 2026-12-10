package com.hatch.engine.run;

// A run that can't go on because of the flow itself, not the infrastructure. The run is stored as FAILED with this
// message; a RabbitMQ or database error is not one of these, and rolls the whole message back for a retry instead.
class FlowRunFailedException extends RuntimeException {

    FlowRunFailedException(String message) {
        super(message);
    }
}
