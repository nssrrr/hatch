package com.hatch.connector.account;

import java.util.LinkedHashMap;
import java.util.Map;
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

    // One token per WhatsApp Business Account the workspace has a number from, keyed by WABA ID. With several numbers of
    // one account, the most recently connected number's token wins: it's the freshest.
    public Map<String, String> byBusinessAccount() {
        Map<String, String> tokens = new LinkedHashMap<>();
        for (WhatsAppAccount account : accounts.findAllByOrderByConnectedAtAsc()) tokens.put(account.getWabaId(), cipher.decrypt(account.getAccessTokenEncrypted()));
        return tokens;
    }
}
