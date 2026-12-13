package com.hatch.connector.template;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import com.fasterxml.jackson.annotation.JsonProperty;
import java.util.List;
import tools.jackson.databind.json.JsonMapper;

// The parts of one of Meta's template components that the Templates page shows. Meta's components carry more (media
// handles, OTP and carousel details), which stays in the stored JSON.
@JsonIgnoreProperties(ignoreUnknown = true)
record TemplateComponent(String type, String format, String text, Example example, List<Button> buttons) {

    static final String HEADER = "HEADER";
    static final String BODY = "BODY";
    static final String FOOTER = "FOOTER";
    static final String BUTTONS = "BUTTONS";

    TemplateComponent {
        buttons = buttons == null ? List.of() : buttons;
    }

    static List<TemplateComponent> allOf(Template template, JsonMapper jsonMapper) {
        return List.of(jsonMapper.readValue(template.getComponents(), TemplateComponent[].class));
    }

    // A template has at most one component of each type; null when it has none
    static TemplateComponent find(List<TemplateComponent> components, String type) {
        for (TemplateComponent component : components) {
            if (type.equals(component.type())) return component;
        }
        return null;
    }

    // The sample values a business gave Meta for the variables: one for a text header's {{1}}, and for the body, lists of
    // values in {{1}}, {{2}} order (one list per example; Meta asks for one)
    @JsonIgnoreProperties(ignoreUnknown = true)
    record Example(@JsonProperty("header_text") List<String> headerText, @JsonProperty("body_text") List<List<String>> bodyText) {
    }

    // QUICK_REPLY, URL, PHONE_NUMBER and others. url and phoneNumber are set only for their own type.
    @JsonIgnoreProperties(ignoreUnknown = true)
    record Button(String type, String text, String url, @JsonProperty("phone_number") String phoneNumber) {
    }
}
