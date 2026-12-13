package com.hatch.engine.secret;

import java.time.Instant;

// The workspace's webhook secret for the Settings card, and when it was made
public record WebhookSecretDto(String secret, Instant madeAt) {
}
