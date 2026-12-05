package com.hatch.platform.workspace;

import java.util.UUID;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

// Only the gateway calls this, with the user's own token, before it forwards a request for a workspace.
// /internal/** is never routed from outside, so the browser can't reach it.
@RestController
public class MembershipController {

    private final MembershipService memberships;

    public MembershipController(MembershipService memberships) {
        this.memberships = memberships;
    }

    // 200 with the role when the signed-in user belongs to the workspace, 404 when they don't
    @GetMapping("/internal/memberships")
    ResponseEntity<MembershipDto> membership(@AuthenticationPrincipal Jwt token, @RequestParam("workspace") UUID workspaceId) {
        return ResponseEntity.of(memberships.roleOf(token.getSubject(), workspaceId).map(MembershipDto::new));
    }

    public record MembershipDto(Role role) {
    }
}
