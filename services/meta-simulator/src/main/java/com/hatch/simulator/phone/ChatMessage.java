package com.hatch.simulator.phone;

import com.hatch.simulator.business.Business;
import com.hatch.simulator.webhook.WebhookPayload;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.Base64;
import java.util.List;
import java.util.Optional;
import java.util.concurrent.ThreadLocalRandom;

// A message on the pretend phone, from the customer or from the business. The wamid is the ID Meta gives every message;
// Hatch dedupes by it. customerName is null on a business message to someone who never wrote. Only business messages
// have a status: where they are on their way to the customer, which Meta reports back with status webhooks. template says
// a business message was a template, filled in as text; quickReplies are its quick-reply buttons, choices an
// interactive message's, with listButton the label of the button that opens them when they're a list. repliesTo is set
// on the customer's tap of one of them: the tapped message's wamid. choiceId is the tapped choice's id and replyType
// Meta's name for the tap (button_reply or list_reply); a tapped quick reply has neither. It stays one flat record because
// the page reads it as JSON; the factories below say which fields each kind of message uses.
public record ChatMessage(String wamid, Sender sender, String phoneNumberId, String customerWaId, String customerName, String text, Instant sentAt, Status status, boolean template, List<String> quickReplies, List<MessageChoice> choices, String listButton, String repliesTo, String choiceId, String replyType) {

    public enum Sender { CUSTOMER, BUSINESS }

    public enum Status { ACCEPTED, SENT, DELIVERED, READ, FAILED }

    static ChatMessage from(CustomerMessage message) {
        return new ChatMessage(newWamid(), Sender.CUSTOMER, message.phoneNumberId(), message.customerWaId(), message.customerName(), message.text(), now(), null, false, List.of(), List.of(), null, null, null, null);
    }

    static ChatMessage businessText(Business business, String customerWaId, String customerName, String text) {
        return fromBusiness(business, customerWaId, customerName, text, false, List.of(), List.of(), null);
    }

    // text is the template filled in
    static ChatMessage businessTemplate(Business business, String customerWaId, String customerName, String text, List<String> quickReplies) {
        return fromBusiness(business, customerWaId, customerName, text, true, quickReplies, List.of(), null);
    }

    // listButton is null for reply buttons
    static ChatMessage businessInteractive(Business business, String customerWaId, String customerName, String text, List<MessageChoice> choices, String listButton) {
        return fromBusiness(business, customerWaId, customerName, text, false, List.of(), choices, listButton);
    }

    private static ChatMessage fromBusiness(Business business, String customerWaId, String customerName, String text, boolean template, List<String> quickReplies, List<MessageChoice> choices, String listButton) {
        return new ChatMessage(newWamid(), Sender.BUSINESS, business.phoneNumberId(), customerWaId, customerName, text, now(), Status.ACCEPTED, template, quickReplies, choices, listButton, null, null, null);
    }

    // The customer's tap of one of tapped's buttons, by its text. Empty when the message has no such button.
    static Optional<ChatMessage> tapOf(ChatMessage tapped, String customerName, String text) {
        if (tapped.quickReplies().contains(text)) return Optional.of(tap(tapped, customerName, text, null, null));
        String replyType = tapped.listButton() == null ? "button_reply" : "list_reply";
        for (MessageChoice choice : tapped.choices()) {
            if (choice.title().equals(text)) return Optional.of(tap(tapped, customerName, text, choice.id(), replyType));
        }
        return Optional.empty();
    }

    private static ChatMessage tap(ChatMessage tapped, String customerName, String text, String choiceId, String replyType) {
        return new ChatMessage(newWamid(), Sender.CUSTOMER, tapped.phoneNumberId(), tapped.customerWaId(), customerName, text, now(), null, false, List.of(), List.of(), null, tapped.wamid(), choiceId, replyType);
    }

    ChatMessage withStatus(Status newStatus) {
        return new ChatMessage(wamid, sender, phoneNumberId, customerWaId, customerName, text, sentAt, newStatus, template, quickReplies, choices, listButton, repliesTo, choiceId, replyType);
    }

    boolean isIn(String chatPhoneNumberId, String chatCustomerWaId) {
        return phoneNumberId.equals(chatPhoneNumberId) && customerWaId.equals(chatCustomerWaId);
    }

    WebhookPayload toWebhookPayload(Business business) {
        WebhookPayload.Contact contact = new WebhookPayload.Contact(new WebhookPayload.Profile(customerName), customerWaId);
        String timestamp = String.valueOf(sentAt.getEpochSecond());
        return WebhookPayload.messages(business, contact, messagePayload(business, timestamp));
    }

    // A tapped quick reply is Meta's "button" message: the button's text, as its payload too, and the template it answers.
    // A tapped reply button or list row is an "interactive" message with a button_reply or list_reply: its id and title.
    private WebhookPayload.Message messagePayload(Business business, String timestamp) {
        if (repliesTo == null) return WebhookPayload.Message.text(customerWaId, wamid, timestamp, text);
        WebhookPayload.Context context = new WebhookPayload.Context(business.phoneNumberDigits(), repliesTo);
        if (choiceId != null) return WebhookPayload.Message.interactiveReply(customerWaId, wamid, timestamp, replyType, new WebhookPayload.Reply(choiceId, text), context);
        return WebhookPayload.Message.button(customerWaId, wamid, timestamp, text, context);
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
