package com.hatch.connector.account;

// Inside the connector only (a Spring event, not RabbitMQ): a number of this business account was just connected in the
// current workspace. Lets templates sync without the account package knowing about templates.
public record NumberConnected(String wabaId) {
}
