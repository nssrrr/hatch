package com.hatch.engine.secret;

import com.hatch.engine.tenancy.WorkspaceTenantResolver;
import java.util.UUID;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

// The Settings card's webhook secret. The gateway only sends X-Workspace-Id after checking the user belongs to that
// workspace; it's required here so a request without one is a 400, not a secret made for no workspace.
@RestController
@RequestMapping("/api/connections/webhook-secret")
class WebhookSecretController {

    private final WebhookSecrets secrets;

    WebhookSecretController(WebhookSecrets secrets) {
        this.secrets = secrets;
    }

    @GetMapping
    WebhookSecretDto current(@RequestHeader(WorkspaceTenantResolver.WORKSPACE_HEADER) UUID workspaceId) {
        return secrets.current();
    }

    @PostMapping("/rotate")
    WebhookSecretDto rotate(@RequestHeader(WorkspaceTenantResolver.WORKSPACE_HEADER) UUID workspaceId) {
        return secrets.rotate();
    }
}
