package com.hatch.simulator.phone;

import com.hatch.simulator.business.Business;
import com.hatch.simulator.webhook.WebhookPayload;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.Base64;
import java.util.List;
import java.util.concurrent.ThreadLocalRandom;

// A message on the pretend phone, from the customer or from the business. The wamid is the ID Meta gives every message;
// Hatch dedupes by it. customerName is null on a business message to someone who never wrote. Only business messages
// have a status: where they are on their way to the customer, which Meta reports back with status webhooks.
public record ChatMessage(String wamid, Sender sender, String phoneNumberId, String customerWaId, String customerName, String text, Instant sentAt, Status status) {

    public enum Sender { CUSTOMER, BUSINESS }

    public enum Status { ACCEPTED, SENT, DELIVERED, READ, FAILED }

    static ChatMessage from(CustomerMessage message) {
        return new ChatMessage(newWamid(), Sender.CUSTOMER, message.phoneNumberId(), message.customerWaId(), message.customerName(), message.text(), now(), null);
    }

    static ChatMessage fromBusiness(Business business, String customerWaId, String customerName, String text) {
        return new ChatMessage(newWamid(), Sender.BUSINESS, business.phoneNumberId(), customerWaId, customerName, text, now(), Status.ACCEPTED);
    }

    ChatMessage withStatus(Status newStatus) {
        return new ChatMessage(wamid, sender, phoneNumberId, customerWaId, customerName, text, sentAt, newStatus);
    }

    boolean isIn(String chatPhoneNumberId, String chatCustomerWaId) {
        return phoneNumberId.equals(chatPhoneNumberId) && customerWaId.equals(chatCustomerWaId);
    }

    WebhookPayload toWebhookPayload(Business business) {
        WebhookPayload.Contact contact = new WebhookPayload.Contact(new WebhookPayload.Profile(customerName), customerWaId);
        String timestamp = String.valueOf(sentAt.getEpochSecond());
        WebhookPayload.Message message = new WebhookPayload.Message(customerWaId, wamid, timestamp, "text", new WebhookPayload.Text(text));
        return WebhookPayload.messages(business, contact, message);
    }

    // The only failure the simulator makes is Meta's for a customer who hasn't written in the last 24 hours
    WebhookPayload toStatusWebhookPayload(Business business) {
        String timestamp = String.valueOf(now().getEpochSecond());
        List<WebhookPayload.Error> errors = status == Status.FAILED ? List.of(WebhookPayload.Error.reEngagementMessage()) : null;
        WebhookPayload.Status update = new WebhookPayload.Status(wamid, status.name().toLowerCase(), timestamp, customerWaId, errors);
        return WebhookPayload.statuses(business, update);
    }

    // Meta's timestamps are whole seconds
    private static Instant now() {
        return Instant.now().truncatedTo(ChronoUnit.SECONDS);
    }

    // Real ones look like "wamid.HBgLMTU1NTAxOTkwMDEVAgASGBQzQTk..." (base64). Hatch only needs them unique.
    private static String newWamid() {
        byte[] random = new byte[24];
        ThreadLocalRandom.current().nextBytes(random);
        return "wamid." + Base64.getEncoder().encodeToString(random);
    }
}
