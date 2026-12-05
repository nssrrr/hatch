package com.hatch.connector.meta;

// Meta refused what we asked with the details the customer gave us (wrong token, wrong ID, missing permission).
// The message is Meta's own explanation, because it's the most useful thing to show the customer.
public class MetaRejectedException extends RuntimeException {

    public MetaRejectedException(String message) {
        super(message);
    }
}
