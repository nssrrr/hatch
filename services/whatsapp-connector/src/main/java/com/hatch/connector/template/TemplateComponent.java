package com.hatch.connector.template;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import java.util.List;

// The parts of one of Meta's template components that the Templates page shows. Meta's components carry much more
// (examples, URLs, phone numbers, OTP and carousel details), which stays in the stored JSON.
@JsonIgnoreProperties(ignoreUnknown = true)
record TemplateComponent(String type, String format, String text, List<Button> buttons) {

    static final String HEADER = "HEADER";
    static final String BODY = "BODY";
    static final String FOOTER = "FOOTER";
    static final String BUTTONS = "BUTTONS";

    TemplateComponent {
        buttons = buttons == null ? List.of() : buttons;
    }

    // QUICK_REPLY, URL, PHONE_NUMBER and others
    @JsonIgnoreProperties(ignoreUnknown = true)
    record Button(String type, String text) {
    }
}
