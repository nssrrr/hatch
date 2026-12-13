package com.hatch.engine.run;

import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

// Fills in a message a flow sends: the contact's details, and {{vars.<name>}} with what the run kept under that name, or
// nothing when it kept nothing (platform-service makes sure some step keeps it, but maybe not on this path). Anything
// else in {{…}} is left as it is.
// All in one pass, so a filled-in value is never read again: a customer whose WhatsApp name is "{{vars.code}}" must
// see that name, not what the run kept under code.
final class MessageText {

    static final String NAME_FALLBACK = "there";

    private static final String VARIABLE_PREFIX = "vars.";
    private static final Pattern PLACEHOLDER = Pattern.compile("\\{\\{(contact\\.name|contact\\.phone|vars\\.[A-Za-z][A-Za-z0-9_]*)}}");

    private MessageText() {
    }

    // contactWaId is the number without the "+", as WhatsApp gives it
    static String render(String text, String contactName, String contactWaId, Map<String, String> variables) {
        String name = contactName == null || contactName.isBlank() ? NAME_FALLBACK : contactName.strip();
        return PLACEHOLDER.matcher(text).replaceAll((found) -> Matcher.quoteReplacement(valueOf(found.group(1), name, contactWaId, variables)));
    }

    private static String valueOf(String placeholder, String name, String contactWaId, Map<String, String> variables) {
        return switch (placeholder) {
            case "contact.name" -> name;
            case "contact.phone" -> "+" + contactWaId;
            default -> variables.getOrDefault(placeholder.substring(VARIABLE_PREFIX.length()), "");
        };
    }
}
