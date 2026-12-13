package com.hatch.platform.workspace;

import java.util.Optional;
import java.util.UUID;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class MembershipService {

    private final WorkspaceMemberRepository members;

    public MembershipService(WorkspaceMemberRepository members) {
        this.members = members;
    }

    @Transactional(readOnly = true)
    public Optional<Role> roleOf(String keycloakId, UUID workspaceId) {
        return members.findRoleOf(keycloakId, workspaceId);
    }

    // Managing the team is the owner's job. The gateway has already checked the user is a member.
    @Transactional(readOnly = true)
    public void requireOwner(String keycloakId, UUID workspaceId) {
        Optional<Role> role = members.findRoleOf(keycloakId, workspaceId);
        if (role.isPresent() && role.get() == Role.OWNER) return;
        throw new NotWorkspaceOwnerException(keycloakId, workspaceId);
    }
}
