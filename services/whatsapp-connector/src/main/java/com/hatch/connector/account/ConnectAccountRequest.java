package com.hatch.connector.account;

// What the customer copies from Meta's dashboard. Both IDs are numbers, which also keeps them safe to put in a Graph API path.
// Pasted values often carry spaces, so they're stripped.
record ConnectAccountRequest(String phoneNumberId, String wabaId, String accessToken) {

    private static final String META_ID = "\\d{1,64}";

    ConnectAccountRequest {
        if (phoneNumberId == null || !phoneNumberId.strip().matches(META_ID)) throw new IllegalArgumentException("The phone number ID must be digits only");
        if (wabaId == null || !wabaId.strip().matches(META_ID)) throw new IllegalArgumentException("The WhatsApp Business Account ID must be digits only");
        if (accessToken == null || accessToken.isBlank()) throw new IllegalArgumentException("The access token is required");
        phoneNumberId = phoneNumberId.strip();
        wabaId = wabaId.strip();
        accessToken = accessToken.strip();
    }
}
