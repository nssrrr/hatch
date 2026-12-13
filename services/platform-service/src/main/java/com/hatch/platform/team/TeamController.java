package com.hatch.platform.team;

import com.hatch.platform.tenancy.WorkspaceTenantResolver;
import com.hatch.platform.workspace.TeamMember;
import java.util.List;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

// The current workspace's team. Memberships aren't tenant-scoped, so the workspace is read from X-Workspace-Id, which the
// gateway has checked against the user's memberships. Any member can see the team; only the owner changes it.
@RestController
@RequestMapping("/api/workspaces")
class TeamController {

    private final TeamService team;
    private final InviteService invites;

    TeamController(TeamService team, InviteService invites) {
        this.team = team;
        this.invites = invites;
    }

    @GetMapping("/members")
    List<TeamMember> members(@RequestHeader(WorkspaceTenantResolver.WORKSPACE_HEADER) UUID workspaceId) {
        return team.members(workspaceId);
    }

    // Removing someone, or with your own ID, leaving
    @DeleteMapping("/members/{userId}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void remove(@RequestHeader(WorkspaceTenantResolver.WORKSPACE_HEADER) UUID workspaceId, @AuthenticationPrincipal Jwt jwt, @PathVariable UUID userId) {
        team.remove(workspaceId, jwt.getSubject(), userId);
    }

    @GetMapping("/invites")
    List<InviteDto> pendingInvites() {
        return invites.pending();
    }

    @PostMapping("/invites")
    @ResponseStatus(HttpStatus.CREATED)
    NewInviteDto invite(@RequestHeader(WorkspaceTenantResolver.WORKSPACE_HEADER) UUID workspaceId, @AuthenticationPrincipal Jwt jwt, @RequestBody NewInviteRequest request) {
        return invites.create(workspaceId, jwt.getSubject(), request.email());
    }

    @DeleteMapping("/invites/{inviteId}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void revoke(@RequestHeader(WorkspaceTenantResolver.WORKSPACE_HEADER) UUID workspaceId, @AuthenticationPrincipal Jwt jwt, @PathVariable UUID inviteId) {
        invites.revoke(workspaceId, jwt.getSubject(), inviteId);
    }
}
