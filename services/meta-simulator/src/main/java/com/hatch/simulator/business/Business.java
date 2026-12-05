package com.hatch.simulator.business;

// A pretend WhatsApp Business Account with one phone number, as Meta would show it in its dashboard
public record Business(String name, String wabaId, String phoneNumberId, String displayPhoneNumber, String accessToken) {

    // Webhooks carry the number as digits only ("15550100001"); the Graph API formats it ("+1 555-010-0001")
    public String phoneNumberDigits() {
        return displayPhoneNumber.replaceAll("\\D", "");
    }
}
