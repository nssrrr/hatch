package com.hatch.engine.run;

import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

// Fills in a message a flow sends: the contact's details, and {{vars.<name>}} with what the run kept under that name, or
// nothing when it kept nothing (platform-service makes sure some step keeps it, but maybe not on this path). Anything
// else in {{…}} is left as it is.
final class MessageText {

    static final String NAME_FALLBACK = "there";

    private static final Pattern VARIABLE = Pattern.compile("\\{\\{vars\\.([A-Za-z][A-Za-z0-9_]*)}}");

    private MessageText() {
    }

    // contactWaId is the number without the "+", as WhatsApp gives it
    static String render(String text, String contactName, String contactWaId, Map<String, String> variables) {
        String name = contactName == null || contactName.isBlank() ? NAME_FALLBACK : contactName.strip();
        String withContact = text.replace("{{contact.name}}", name).replace("{{contact.phone}}", "+" + contactWaId);
        return VARIABLE.matcher(withContact).replaceAll((found) -> Matcher.quoteReplacement(variables.getOrDefault(found.group(1), "")));
    }
}
