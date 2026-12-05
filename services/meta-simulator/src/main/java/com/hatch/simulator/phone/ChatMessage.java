package com.hatch.simulator.phone;

import com.hatch.simulator.business.Business;
import com.hatch.simulator.webhook.WebhookPayload;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.Base64;
import java.util.concurrent.ThreadLocalRandom;

// A message on the pretend phone. The wamid is the ID Meta gives every message; Hatch dedupes by it.
public record ChatMessage(String wamid, String phoneNumberId, String customerWaId, String customerName, String text, Instant sentAt) {

    static ChatMessage from(CustomerMessage message) {
        Instant now = Instant.now().truncatedTo(ChronoUnit.SECONDS);
        return new ChatMessage(newWamid(), message.phoneNumberId(), message.customerWaId(), message.customerName(), message.text(), now);
    }

    WebhookPayload toWebhookPayload(Business business) {
        WebhookPayload.Contact contact = new WebhookPayload.Contact(new WebhookPayload.Profile(customerName), customerWaId);
        String timestamp = String.valueOf(sentAt.getEpochSecond());
        WebhookPayload.Message message = new WebhookPayload.Message(customerWaId, wamid, timestamp, "text", new WebhookPayload.Text(text));
        return WebhookPayload.messages(business, contact, message);
    }

    // Real ones look like "wamid.HBgLMTU1NTAxOTkwMDEVAgASGBQzQTk..." (base64). Hatch only needs them unique.
    private static String newWamid() {
        byte[] random = new byte[24];
        ThreadLocalRandom.current().nextBytes(random);
        return "wamid." + Base64.getEncoder().encodeToString(random);
    }
}
