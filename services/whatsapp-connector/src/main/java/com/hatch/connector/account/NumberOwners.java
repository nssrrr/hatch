package com.hatch.connector.account;

import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.stereotype.Component;

// Which workspaces connected numbers belong to. Webhooks arrive without a workspace, so these are the only reads that
// cross workspaces (see decisions.md). A number belongs to one workspace at most; a business account's numbers can be
// spread over several.
@Component
public class NumberOwners {

    private final WhatsAppAccountRepository accounts;

    NumberOwners(WhatsAppAccountRepository accounts) {
        this.accounts = accounts;
    }

    public Optional<UUID> workspaceOf(String phoneNumberId) {
        return accounts.findWorkspaceIdAcrossWorkspaces(phoneNumberId);
    }

    public List<UUID> workspacesOfBusinessAccount(String wabaId) {
        return accounts.findWorkspaceIdsByWabaIdAcrossWorkspaces(wabaId);
    }
}
