package com.hatch.connector.account;

import org.springframework.stereotype.Component;

// The decrypted access token of one of the current workspace's numbers, for a call to Meta. The lookup goes through the
// @TenantId filter, so a workspace can only ever use its own numbers' tokens. Never log what this returns.
@Component
public class AccessTokens {

    private final WhatsAppAccountRepository accounts;
    private final TokenCipher cipher;

    AccessTokens(WhatsAppAccountRepository accounts, TokenCipher cipher) {
        this.accounts = accounts;
        this.cipher = cipher;
    }

    public String of(String phoneNumberId) {
        WhatsAppAccount account = accounts.findByPhoneNumberId(phoneNumberId).orElseThrow(() -> new IllegalStateException("Phone number ID " + phoneNumberId + " isn't connected in this workspace"));
        return cipher.decrypt(account.getAccessTokenEncrypted());
    }
}
