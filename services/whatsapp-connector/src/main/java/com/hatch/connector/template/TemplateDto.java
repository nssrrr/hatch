package com.hatch.connector.template;

import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

// A template as the Templates page shows it: Meta's components flattened into header, body, footer and buttons.
// header is null when the template has none; its format is TEXT, IMAGE, VIDEO, DOCUMENT or LOCATION.
// bodyExamples are the sample values for the body's {{1}}, {{2}}…, in order, so the page can preview the message.
record TemplateDto(UUID id, String wabaId, String name, String language, String category, String status, String rejectedReason, Header header, String body, List<String> bodyExamples, String footer, List<Button> buttons, Instant syncedAt) {

    static TemplateDto from(Template template, List<TemplateComponent> components) {
        TemplateComponent header = TemplateComponent.find(components, TemplateComponent.HEADER);
        TemplateComponent body = TemplateComponent.find(components, TemplateComponent.BODY);
        String footer = textOf(TemplateComponent.find(components, TemplateComponent.FOOTER));
        TemplateComponent buttons = TemplateComponent.find(components, TemplateComponent.BUTTONS);
        return new TemplateDto(template.getId(), template.getWabaId(), template.getName(), template.getLanguage(), template.getCategory(), template.getStatus(), template.getRejectedReason(), Header.from(header), textOf(body), bodyExamplesOf(body), footer, Button.allFrom(buttons), template.getSyncedAt());
    }

    private static String textOf(TemplateComponent component) {
        return component == null ? null : component.text();
    }

    // The first example Meta holds; the page only needs one
    private static List<String> bodyExamplesOf(TemplateComponent body) {
        if (body == null || body.example() == null) return List.of();
        List<List<String>> examples = body.example().bodyText();
        if (examples == null || examples.isEmpty()) return List.of();
        return examples.getFirst();
    }

    // example is the sample value for a text header's {{1}}, or null
    record Header(String format, String text, String example) {

        static Header from(TemplateComponent component) {
            if (component == null) return null;
            return new Header(component.format(), component.text(), exampleOf(component));
        }

        private static String exampleOf(TemplateComponent component) {
            if (component.example() == null) return null;
            List<String> examples = component.example().headerText();
            if (examples == null || examples.isEmpty()) return null;
            return examples.getFirst();
        }
    }

    // url for a URL button, phoneNumber for a PHONE_NUMBER one, null otherwise
    record Button(String type, String text, String url, String phoneNumber) {

        static List<Button> allFrom(TemplateComponent component) {
            List<Button> buttons = new ArrayList<>();
            if (component == null) return buttons;
            for (TemplateComponent.Button button : component.buttons()) buttons.add(new Button(button.type(), button.text(), button.url(), button.phoneNumber()));
            return buttons;
        }
    }
}
