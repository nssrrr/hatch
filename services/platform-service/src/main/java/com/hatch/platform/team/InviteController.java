package com.hatch.platform.team;

import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

// Opening an invite link, for anyone signed in. Not about the current workspace: the invite says which one it's for.
// Both are POSTs so the token travels in the body, never in a URL that could be logged.
@RestController
@RequestMapping("/api/invites")
class InviteController {

    private final InviteService invites;

    InviteController(InviteService invites) {
        this.invites = invites;
    }

    @PostMapping("/lookup")
    InvitePreviewDto lookup(@RequestBody InviteTokenRequest request) {
        return invites.lookup(request.token());
    }

    // A missing email_verified claim fails closed: if the realm ever stops sending it, joining locks rather than opens
    @PostMapping("/accept")
    JoinedWorkspaceDto accept(@AuthenticationPrincipal Jwt jwt, @RequestBody InviteTokenRequest request) {
        boolean emailConfirmed = Boolean.TRUE.equals(jwt.getClaimAsBoolean("email_verified"));
        return invites.accept(request.token(), jwt.getSubject(), jwt.getClaimAsString("email"), emailConfirmed);
    }
}
