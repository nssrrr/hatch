package com.hatch.engine.run;

// Fills in the contact's details in a message a flow sends. Anything else in {{…}} is left as it is: 010 adds variables.
final class MessageText {

    static final String NAME_FALLBACK = "there";

    private MessageText() {
    }

    // contactWaId is the number without the "+", as WhatsApp gives it
    static String render(String text, String contactName, String contactWaId) {
        String name = contactName == null || contactName.isBlank() ? NAME_FALLBACK : contactName.strip();
        return text.replace("{{contact.name}}", name).replace("{{contact.phone}}", "+" + contactWaId);
    }
}
