package com.hatch.connector.webhook;

import com.fasterxml.jackson.annotation.JsonProperty;
import com.hatch.connector.template.TemplateStatusUpdate;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;

// The parts of Meta's webhook body that we read; everything else is ignored. One POST can carry several entries, each
// entry several changes. What a change's value holds depends on its field: for "messages", incoming messages, status
// updates, or both; for "message_template_status_update", a template's new status.
record MetaWebhook(List<Entry> entry) {

    static final String TEMPLATE_STATUS_FIELD = "message_template_status_update";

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

    List<TemplateStatusUpdate> templateStatusUpdates() {
        List<TemplateStatusUpdate> updates = new ArrayList<>();
        for (Entry item : entry) {
            updates.addAll(item.templateStatusUpdates());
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

    // id is the WhatsApp Business Account's ID. time (Unix seconds) only comes with template changes.
    record Entry(String id, Long time, List<Change> changes) {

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

        List<TemplateStatusUpdate> templateStatusUpdates() {
            List<TemplateStatusUpdate> updates = new ArrayList<>();
            for (Change change : changes) {
                if (!TEMPLATE_STATUS_FIELD.equals(change.field()) || change.value() == null) continue;
                updates.add(change.value().toTemplateStatusUpdate(id, time));
            }
            return updates;
        }
    }

    record Change(String field, Value value) {
    }

    // One record for every field's value, as Meta's own docs treat it: each field fills its own parts, the rest stay null
    record Value(Metadata metadata, List<Contact> contacts, List<Message> messages, List<Status> statuses, String event, @JsonProperty("message_template_id") Long messageTemplateId, String reason) {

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

        // event is the template's new status. The template's ID is a number in this webhook, a string everywhere else.
        TemplateStatusUpdate toTemplateStatusUpdate(String wabaId, Long time) {
            if (messageTemplateId == null || event == null) throw new IllegalArgumentException("Meta sent a template status update without its template ID or event, for WhatsApp Business Account " + wabaId);
            if (time == null) throw new IllegalArgumentException("Meta sent status " + event + " of template " + messageTemplateId + " without a time");
            return TemplateStatusUpdate.from(wabaId, String.valueOf(messageTemplateId), event, reason, Instant.ofEpochSecond(time));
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

    // timestamp is when the customer sent it, in Unix seconds, as a string. A tapped quick reply under a template is
    // type "button", with the button's text; a tapped reply button or list row is type "interactive". Either is passed on
    // with its title as the message's text, like a typed one, and its ID (a quick reply's payload) as the choice.
    record Message(String from, String id, String timestamp, String type, Text text, Button button, Interactive interactive) {

        IncomingMessage toIncoming(String phoneNumberId, String contactName) {
            return new IncomingMessage(id, phoneNumberId, from, contactName, type, body(), Instant.ofEpochSecond(Long.parseLong(timestamp)), choiceId());
        }

        private String body() {
            if (text != null) return text.body();
            if (button != null) return button.text();
            if (interactive != null) return interactive.reply().title();
            return null;
        }

        private String choiceId() {
            if (button != null) return button.payload();
            if (interactive != null) return interactive.reply().id();
            return null;
        }
    }

    record Text(String body) {
    }

    // payload is the button's own payload, which for a template's quick reply is its text unless the business set one
    record Button(String text, String payload) {
    }

    // type is button_reply or list_reply, and says which of the two is there
    record Interactive(String type, @JsonProperty("button_reply") Reply buttonReply, @JsonProperty("list_reply") Reply listReply) {

        Reply reply() {
            if (buttonReply != null) return buttonReply;
            if (listReply != null) return listReply;
            throw new IllegalArgumentException("Meta sent an interactive reply of type " + type + " without the reply itself");
        }
    }

    record Reply(String id, String title, String description) {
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
