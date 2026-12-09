package com.hatch.simulator.business;

import java.util.List;

// A message template as Meta's WhatsApp Manager holds it, seeded from application.yml. Serialised as it is (snake_case,
// nulls left out), it's one item of the Graph API's message_templates answer.
public record Template(String id, String name, String language, String status, String category, String rejectedReason, List<Component> components) {

    public Template {
        components = components == null ? List.of() : components;
    }

    // HEADER, BODY, FOOTER or BUTTONS. A header's format is TEXT, IMAGE, VIDEO, DOCUMENT or LOCATION.
    public record Component(String type, String format, String text, Example example, List<Button> buttons) {
    }

    // The sample values Meta asks for when a template has variables: body_text holds one list of values per example
    public record Example(List<String> headerText, List<String> headerHandle, List<List<String>> bodyText) {
    }

    // QUICK_REPLY, URL or PHONE_NUMBER
    public record Button(String type, String text, String url, String phoneNumber) {
    }
}
