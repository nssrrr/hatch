package com.hatch.events.flow;

import java.util.List;

// Sends one of the business's approved templates, which WhatsApp allows outside the 24-hour window too. templateName and
// language say which; header and body are its text as the builder picked it (header null unless it's text), and
// headerValues and bodyValues fill its {{1}}, {{2}}… in order. Each value is filled in like a message's text first.
// With waitForTap the run waits after sending, as on Buttons. quickReplies are the template's quick-reply buttons as
// picked; a tap leaves by the output named by its button's text, which is the payload Meta sends back, and anything else
// by other. variable, if set, keeps the tapped text or the typed reply.
// Output ports: next, or with waitForTap one per quick reply and other.
// waitForTap is a Boolean, not a boolean: a step saved before it existed has no such field, and Jackson 3 refuses a
// missing primitive. It's never null once built.
public record SendTemplateNode(String id, Position position, String templateName, String language, String header, String body, List<String> headerValues, List<String> bodyValues, Boolean waitForTap, List<String> quickReplies, String variable) implements FlowNode {

    public SendTemplateNode {
        headerValues = headerValues == null ? List.of() : headerValues;
        bodyValues = bodyValues == null ? List.of() : bodyValues;
        quickReplies = quickReplies == null ? List.of() : quickReplies;
        waitForTap = waitForTap != null && waitForTap;
    }
}
