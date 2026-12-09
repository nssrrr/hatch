package com.hatch.connector.template;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

// A template as the Templates page shows it: Meta's components flattened into header, body, footer and buttons.
// header is null when the template has none; its format is TEXT, IMAGE, VIDEO, DOCUMENT or LOCATION.
record TemplateDto(UUID id, String wabaId, String name, String language, String category, String status, String rejectedReason, Header header, String body, String footer, List<TemplateComponent.Button> buttons, Instant syncedAt) {

    static TemplateDto from(Template template, List<TemplateComponent> components) {
        TemplateComponent header = find(components, TemplateComponent.HEADER);
        String body = textOf(find(components, TemplateComponent.BODY));
        String footer = textOf(find(components, TemplateComponent.FOOTER));
        TemplateComponent buttons = find(components, TemplateComponent.BUTTONS);
        return new TemplateDto(template.getId(), template.getWabaId(), template.getName(), template.getLanguage(), template.getCategory(), template.getStatus(), template.getRejectedReason(), Header.from(header), body, footer, buttons == null ? List.of() : buttons.buttons(), template.getSyncedAt());
    }

    private static TemplateComponent find(List<TemplateComponent> components, String type) {
        for (TemplateComponent component : components) {
            if (type.equals(component.type())) return component;
        }
        return null;
    }

    private static String textOf(TemplateComponent component) {
        return component == null ? null : component.text();
    }

    record Header(String format, String text) {

        static Header from(TemplateComponent component) {
            if (component == null) return null;
            return new Header(component.format(), component.text());
        }
    }
}
