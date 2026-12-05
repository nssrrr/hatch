package com.hatch.connector.account;

import com.hatch.connector.tenancy.WorkspaceTenantResolver;
import java.util.List;
import java.util.UUID;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

// The workspace header is required on connect: without it a number would belong to no workspace (the gateway checks it)
@RestController
@RequestMapping("/api/whatsapp/accounts")
class WhatsAppAccountController {

    private final WhatsAppAccountService accounts;

    WhatsAppAccountController(WhatsAppAccountService accounts) {
        this.accounts = accounts;
    }

    @GetMapping
    List<WhatsAppAccountDto> list() {
        return accounts.list();
    }

    @PostMapping
    WhatsAppAccountDto connect(@RequestHeader(WorkspaceTenantResolver.WORKSPACE_HEADER) UUID workspaceId, @RequestBody ConnectAccountRequest request) {
        return accounts.connect(workspaceId, request);
    }
}
