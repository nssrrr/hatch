package com.hatch.simulator.business;

import java.util.List;

// A pretend WhatsApp Business Account with one phone number and its message templates, as Meta would show it in its dashboard
public record Business(String name, String wabaId, String phoneNumberId, String displayPhoneNumber, String accessToken, List<Template> templates) {

    public Business {
        templates = templates == null ? List.of() : templates;
    }

    // Webhooks carry the number as digits only ("15550100001"); the Graph API formats it ("+1 555-010-0001")
    public String phoneNumberDigits() {
        return displayPhoneNumber.replaceAll("\\D", "");
    }
}
