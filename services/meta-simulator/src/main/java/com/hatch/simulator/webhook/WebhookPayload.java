package com.hatch.simulator.webhook;

import com.hatch.simulator.business.Business;
import com.hatch.simulator.business.Template;
import java.time.Instant;
import java.util.List;

// The body of a Meta webhook (snake_case once serialised, nulls left out). entry[].changes[].value depends on the
// change's field:
// - "messages": the business number's metadata, and either what a customer wrote or how the business's own message is
//   getting on. Shaped like the "messages" and "statuses" samples in Meta's Cloud API docs.
// - "message_template_status_update": a template's new status. Shaped like Meta's sample for that field.
public record WebhookPayload(String object, List<Entry> entry) {

    private static final String OBJECT = "whatsapp_business_account";

    public static WebhookPayload messages(Business business, Contact contact, Message message) {
        return of(business, new Value("whatsapp", metadataOf(business), List.of(contact), List.of(message), null));
    }

    public static WebhookPayload statuses(Business business, Status status) {
        return of(business, new Value("whatsapp", metadataOf(business), null, null, List.of(status)));
    }

    // entry.time is when it changed, in Unix seconds. The template's ID is a number here, unlike in the Graph API.
    public static WebhookPayload templateStatus(Business business, Template template, Instant at) {
        TemplateStatus value = new TemplateStatus(template.status(), Long.parseLong(template.id()), template.name(), template.language(), template.rejectedReason());
        Entry entry = new Entry(business.wabaId(), at.getEpochSecond(), List.of(new Change(value, "message_template_status_update")));
        return new WebhookPayload(OBJECT, List.of(entry));
    }

    private static WebhookPayload of(Business business, Value value) {
        Entry entry = new Entry(business.wabaId(), null, List.of(new Change(value, "messages")));
        return new WebhookPayload(OBJECT, List.of(entry));
    }

    private static Metadata metadataOf(Business business) {
        return new Metadata(business.phoneNumberDigits(), business.phoneNumberId());
    }

    // time is only there for template changes, as in Meta's samples
    public record Entry(String id, Long time, List<Change> changes) {
    }

    public record Change(ChangeValue value, String field) {
    }

    // Two kinds today, one per field the simulator sends
    public sealed interface ChangeValue permits Value, TemplateStatus {
    }

    public record Value(String messagingProduct, Metadata metadata, List<Contact> contacts, List<Message> messages, List<Status> statuses) implements ChangeValue {
    }

    // event is the template's new status; reason is NONE unless it was rejected
    public record TemplateStatus(String event, long messageTemplateId, String messageTemplateName, String messageTemplateLanguage, String reason) implements ChangeValue {
    }

    public record Metadata(String displayPhoneNumber, String phoneNumberId) {
    }

    public record Contact(Profile profile, String waId) {
    }

    public record Profile(String name) {
    }

    // A text message has text; a tapped quick reply has button and a tapped reply button interactive, each with context
    // naming the message it answers
    public record Message(Context context, String from, String id, String timestamp, String type, Text text, Button button, Interactive interactive) {

        public static Message text(String from, String id, String timestamp, String body) {
            return new Message(null, from, id, timestamp, "text", new Text(body), null, null);
        }

        public static Message button(String from, String id, String timestamp, String text, Context context) {
            return new Message(context, from, id, timestamp, "button", null, new Button(text, text), null);
        }

        // replyType is button_reply or list_reply
        public static Message interactiveReply(String from, String id, String timestamp, String replyType, Reply reply, Context context) {
            Interactive interactive = "list_reply".equals(replyType) ? new Interactive(replyType, null, reply) : new Interactive(replyType, reply, null);
            return new Message(context, from, id, timestamp, "interactive", null, null, interactive);
        }
    }

    // type says which reply is there: buttonReply or listReply
    public record Interactive(String type, Reply buttonReply, Reply listReply) {
    }

    public record Reply(String id, String title) {
    }

    public record Button(String text, String payload) {
    }

    // from is the business's number, digits only; id is the wamid of the business's message
    public record Context(String from, String id) {
    }

    public record Text(String body) {
    }

    // status is sent, delivered, read or failed. errors is only there when it failed.
    public record Status(String id, String status, String timestamp, String recipientId, List<Error> errors) {
    }

    public record Error(int code, String title, String message, ErrorData errorData, String href) {

        // Meta's error for a free-form message to a customer who hasn't written in the last 24 hours, word for word
        public static Error reEngagementMessage() {
            ErrorData data = new ErrorData("Message failed to send because more than 24 hours have passed since the customer last replied to this number.");
            return new Error(131047, "Re-engagement message", "Re-engagement message", data, "https://developers.facebook.com/docs/whatsapp/cloud-api/support/error-codes/");
        }
    }

    public record ErrorData(String details) {
    }
}
