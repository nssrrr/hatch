package com.hatch.connector.account;

import java.time.Instant;
import java.util.UUID;

// What the frontend sees of a connected number. Never the access token, not even encrypted.
record WhatsAppAccountDto(UUID id, String phoneNumberId, String wabaId, String displayNumber, String verifiedName, Instant connectedAt) {

    static WhatsAppAccountDto from(WhatsAppAccount account) {
        return new WhatsAppAccountDto(account.getId(), account.getPhoneNumberId(), account.getWabaId(), account.getDisplayNumber(), account.getVerifiedName(), account.getConnectedAt());
    }
}
