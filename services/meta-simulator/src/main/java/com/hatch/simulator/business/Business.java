package com.hatch.simulator.business;

import java.util.List;
import java.util.Locale;

// A pretend WhatsApp Business Account with one phone number and its message templates, as Meta would show it in its dashboard
public record Business(String name, String wabaId, String phoneNumberId, String displayPhoneNumber, String accessToken, List<Template> templates) {

    public Business {
        templates = templates == null ? List.of() : templates;
    }

    // The last part of its pretend system's address, /hooks/<hookName>: "Sunny Side Bakery" is sunny-side-bakery
    public String hookName() {
        return name.toLowerCase(Locale.ROOT).replaceAll("[^a-z0-9]+", "-").replaceAll("^-|-$", "");
    }

    // Webhooks carry the number as digits only ("15550100001"); the Graph API formats it ("+1 555-010-0001")
    public String phoneNumberDigits() {
        return displayPhoneNumber.replaceAll("\\D", "");
    }
}
