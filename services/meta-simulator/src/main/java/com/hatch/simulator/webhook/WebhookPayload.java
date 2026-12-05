package com.hatch.simulator.webhook;

import com.hatch.simulator.business.Business;
import java.util.List;

// The body of a Meta webhook (snake_case once serialised): entry[].changes[].value holds the business number's metadata,
// who wrote, and what they wrote. Shaped like the "messages" sample in Meta's Cloud API docs.
public record WebhookPayload(String object, List<Entry> entry) {

    public static WebhookPayload messages(Business business, Contact contact, Message message) {
        Metadata metadata = new Metadata(business.phoneNumberDigits(), business.phoneNumberId());
        Value value = new Value("whatsapp", metadata, List.of(contact), List.of(message));
        Entry entry = new Entry(business.wabaId(), List.of(new Change(value, "messages")));
        return new WebhookPayload("whatsapp_business_account", List.of(entry));
    }

    public record Entry(String id, List<Change> changes) {
    }

    public record Change(Value value, String field) {
    }

    public record Value(String messagingProduct, Metadata metadata, List<Contact> contacts, List<Message> messages) {
    }

    public record Metadata(String displayPhoneNumber, String phoneNumberId) {
    }

    public record Contact(Profile profile, String waId) {
    }

    public record Profile(String name) {
    }

    public record Message(String from, String id, String timestamp, String type, Text text) {
    }

    public record Text(String body) {
    }
}
