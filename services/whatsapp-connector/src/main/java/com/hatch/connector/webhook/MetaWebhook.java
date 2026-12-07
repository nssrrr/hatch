package com.hatch.connector.webhook;

import com.fasterxml.jackson.annotation.JsonProperty;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;

// The parts of Meta's webhook body that we read; everything else is ignored. One POST can carry several entries, each
// entry several changes, and each change's value holds incoming messages, status updates, or both.
record MetaWebhook(List<Entry> entry) {

    MetaWebhook {
        entry = entry == null ? List.of() : entry;
    }

    List<Value> values() {
        List<Value> values = new ArrayList<>();
        for (Entry item : entry) {
            values.addAll(item.values());
        }
        return values;
    }

    List<IncomingMessage> incomingMessages() {
        List<IncomingMessage> incoming = new ArrayList<>();
        for (Value value : values()) {
            incoming.addAll(value.incomingMessages());
        }
        return incoming;
    }

    List<StatusUpdate> statusUpdates() {
        List<StatusUpdate> updates = new ArrayList<>();
        for (Value value : values()) {
            updates.addAll(value.statusUpdates());
        }
        return updates;
    }

    int messageCount() {
        int count = 0;
        for (Value value : values()) {
            count += value.messages().size();
        }
        return count;
    }

    int statusCount() {
        int count = 0;
        for (Value value : values()) {
            count += value.statuses().size();
        }
        return count;
    }

    record Entry(List<Change> changes) {

        Entry {
            changes = changes == null ? List.of() : changes;
        }

        List<Value> values() {
            List<Value> values = new ArrayList<>();
            for (Change change : changes) {
                if (change.value() == null) continue;
                values.add(change.value());
            }
            return values;
        }
    }

    record Change(String field, Value value) {
    }

    record Value(Metadata metadata, List<Contact> contacts, List<Message> messages, List<Status> statuses) {

        Value {
            contacts = contacts == null ? List.of() : contacts;
            messages = messages == null ? List.of() : messages;
            statuses = statuses == null ? List.of() : statuses;
        }

        List<IncomingMessage> incomingMessages() {
            if (messages.isEmpty()) return List.of();
            if (metadata == null) throw new IllegalArgumentException("Meta sent " + messages.size() + " messages without metadata, so there's no phone number ID to route them by");
            List<IncomingMessage> incoming = new ArrayList<>();
            for (Message message : messages) {
                incoming.add(message.toIncoming(metadata.phoneNumberId(), nameOf(message.from())));
            }
            return incoming;
        }

        List<StatusUpdate> statusUpdates() {
            if (statuses.isEmpty()) return List.of();
            if (metadata == null) throw new IllegalArgumentException("Meta sent " + statuses.size() + " statuses without metadata, so there's no phone number ID to route them by");
            List<StatusUpdate> updates = new ArrayList<>();
            for (Status status : statuses) {
                updates.add(status.toUpdate(metadata.phoneNumberId()));
            }
            return updates;
        }

        // The sender's profile sits in contacts[], matched by WhatsApp ID. Meta can leave it out.
        private String nameOf(String waId) {
            for (Contact contact : contacts) {
                if (!contact.waId().equals(waId)) continue;
                return contact.name();
            }
            return null;
        }
    }

    record Metadata(@JsonProperty("phone_number_id") String phoneNumberId) {
    }

    record Contact(Profile profile, @JsonProperty("wa_id") String waId) {

        String name() {
            return profile == null ? null : profile.name();
        }
    }

    record Profile(String name) {
    }

    // timestamp is when the customer sent it, in Unix seconds, as a string
    record Message(String from, String id, String timestamp, String type, Text text) {

        IncomingMessage toIncoming(String phoneNumberId, String contactName) {
            String body = text == null ? null : text.body();
            return new IncomingMessage(id, phoneNumberId, from, contactName, type, body, Instant.ofEpochSecond(Long.parseLong(timestamp)));
        }
    }

    record Text(String body) {
    }

    // Where a message we sent is now. id is its wamid; timestamp is Unix seconds, as a string. errors only when it failed.
    record Status(String id, String status, String timestamp, List<Error> errors) {

        Status {
            errors = errors == null ? List.of() : errors;
        }

        StatusUpdate toUpdate(String phoneNumberId) {
            return new StatusUpdate(phoneNumberId, id, status, Instant.ofEpochSecond(Long.parseLong(timestamp)), reason());
        }

        // Meta's details are the explanation meant for people; the title is the short name of the error
        private String reason() {
            if (errors.isEmpty()) return null;
            Error error = errors.getFirst();
            if (error.errorData() != null && error.errorData().details() != null) return error.errorData().details();
            return error.title();
        }
    }

    record Error(Integer code, String title, @JsonProperty("error_data") ErrorData errorData) {
    }

    record ErrorData(String details) {
    }
}
