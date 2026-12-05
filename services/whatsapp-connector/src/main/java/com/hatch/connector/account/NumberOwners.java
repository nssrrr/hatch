package com.hatch.connector.account;

import java.util.Optional;
import java.util.UUID;
import org.springframework.stereotype.Component;

// Which workspace a connected number belongs to. Webhooks arrive without a workspace, so this is the one read that crosses
// workspaces (see decisions.md). A number belongs to one workspace at most, so the answer is never ambiguous.
@Component
public class NumberOwners {

    private final WhatsAppAccountRepository accounts;

    NumberOwners(WhatsAppAccountRepository accounts) {
        this.accounts = accounts;
    }

    public Optional<UUID> workspaceOf(String phoneNumberId) {
        return accounts.findWorkspaceIdAcrossWorkspaces(phoneNumberId);
    }
}
