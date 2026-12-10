package com.hatch.simulator.business;

import java.util.List;

// A message template as Meta's WhatsApp Manager holds it, seeded from application.yml. Serialised as it is (snake_case,
// nulls left out), it's one item of the Graph API's message_templates answer.
public record Template(String id, String name, String language, String status, String category, String rejectedReason, List<Component> components) {

    public static final String PENDING = "PENDING";
    public static final String REJECTED = "REJECTED";
    // Meta's rejected_reason for a template that isn't rejected
    public static final String NO_REASON = "NONE";

    public Template {
        components = components == null ? List.of() : components;
    }

    // A template the business has just submitted: Meta reviews it before it can be sent
    public static Template submitted(String id, String name, String language, String category, String body) {
        return new Template(id, name, language, PENDING, category, NO_REASON, List.of(new Component("BODY", null, body, null, null)));
    }

    public Template withStatus(String newStatus, String newRejectedReason) {
        return new Template(id, name, language, newStatus, category, newRejectedReason, components);
    }

    // HEADER, BODY, FOOTER or BUTTONS. A header's format is TEXT, IMAGE, VIDEO, DOCUMENT or LOCATION.
    public record Component(String type, String format, String text, Example example, List<Button> buttons) { }

    // The sample values Meta asks for when a template has variables: body_text holds one list of values per example
    public record Example(List<String> headerText, List<String> headerHandle, List<List<String>> bodyText) { }

    // QUICK_REPLY, URL or PHONE_NUMBER
    public record Button(String type, String text, String url, String phoneNumber) { }
}
