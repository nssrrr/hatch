package com.hatch.connector.account;

import org.springframework.stereotype.Component;

// The WhatsApp Business Account one of the current workspace's numbers belongs to. Through the @TenantId filter, like
// AccessTokens, so another workspace's number is "not connected".
@Component
public class BusinessAccounts {

    private final WhatsAppAccountRepository accounts;

    BusinessAccounts(WhatsAppAccountRepository accounts) {
        this.accounts = accounts;
    }

    public String of(String phoneNumberId) {
        return accounts.getByPhoneNumberId(phoneNumberId).getWabaId();
    }
}
