package com.hatch.connector.account;

// A phone number belongs to one workspace only, because Meta's webhooks for it must land in exactly one place
public class NumberAlreadyConnectedException extends RuntimeException {

    NumberAlreadyConnectedException(String phoneNumberId, Throwable cause) {
        super("Phone number ID " + phoneNumberId + " is already connected to another workspace", cause);
    }
}
