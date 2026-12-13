package com.hatch.platform.team;

import com.hatch.platform.user.User;
import com.hatch.platform.user.UserRepository;
import com.hatch.platform.workspace.MembershipService;
import com.hatch.platform.workspace.TeamMember;
import com.hatch.platform.workspace.WorkspaceMember;
import com.hatch.platform.workspace.WorkspaceMemberId;
import com.hatch.platform.workspace.WorkspaceMemberRepository;
import java.util.List;
import java.util.UUID;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

// Who is on a workspace's team, and taking people off it. Memberships aren't tenant-scoped (they're what tenancy is built
// on), so the workspace is passed in: the one in X-Workspace-Id, which the gateway has checked the caller belongs to.
@Service
public class TeamService {

    private final WorkspaceMemberRepository members;
    private final UserRepository users;
    private final MembershipService memberships;

    TeamService(WorkspaceMemberRepository members, UserRepository users, MembershipService memberships) {
        this.members = members;
        this.users = users;
        this.memberships = memberships;
    }

    @Transactional(readOnly = true)
    public List<TeamMember> members(UUID workspaceId) {
        return members.findTeamOf(workspaceId);
    }

    // The owner removes anyone else; a member can only remove themselves, which is leaving. The gateway keeps a confirmed
    // membership for up to 60 seconds, so someone removed can still get in for that long (decisions.md, 2026-12-01).
    @Transactional
    public void remove(UUID workspaceId, String keycloakId, UUID userId) {
        User caller = users.findByKeycloakId(keycloakId).orElseThrow(() -> new IllegalStateException("No user for Keycloak ID " + keycloakId));
        if (!caller.getId().equals(userId)) memberships.requireOwner(keycloakId, workspaceId);
        WorkspaceMember member = members.findById(new WorkspaceMemberId(workspaceId, userId)).orElseThrow(() -> new NotOnTeamException(userId, workspaceId));
        if (member.isOwner()) throw new OwnerStaysException(workspaceId);
        members.delete(member);
    }
}
