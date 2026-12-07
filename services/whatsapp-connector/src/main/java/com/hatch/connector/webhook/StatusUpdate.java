package com.hatch.connector.webhook;

import java.time.Instant;

// One status of a message we sent, as read from Meta's webhook, before we know whose it is. status is Meta's word for it
// (sent, delivered, read, failed, and others Hatch doesn't track). reason is only there when it failed.
record StatusUpdate(String phoneNumberId, String wamid, String status, Instant at, String reason) {
}
