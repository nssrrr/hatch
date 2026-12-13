package com.hatch.events;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

// message.send: please send this message to a customer from one of the workspace's numbers. messageId is the sender's ID
// for the message and the dedupe key: the same messageId is sent at most once. to is the customer's WhatsApp ID.
// type is "text", with text as the body, or "template", with template saying which approved template and the values for
// its variables (text is then the filled-in body, for the inbox to show), or "interactive", with interactive holding
// the choices to tap under text (only within the 24-hour window, like text). sender says who wrote it: an agent in the
// inbox, or a bot (flow-engine). The inbox stores bot messages from this event; an agent's message it already stored.
public record MessageSend(UUID eventId, UUID workspaceId, Instant occurredAt, UUID messageId, String phoneNumberId, String to, String type, String text, Sender sender, Template template, Interactive interactive) {

    public static final String ROUTING_KEY = "message.send";

    public enum Sender { AGENT, BOT }

    // Values in order: headerValues fills the header's {{1}}, bodyValues the body's {{1}}, {{2}}…
    public record Template(String name, String language, List<String> headerValues, List<String> bodyValues) {
    }

    // kind is "buttons" (up to three reply buttons) or "list" (a menu behind buttonLabel). A tap comes back in
    // message.received with the choice's id as choiceId.
    public record Interactive(String kind, String buttonLabel, List<Choice> choices) {

        public record Choice(String id, String title, String description) {
        }
    }
}
