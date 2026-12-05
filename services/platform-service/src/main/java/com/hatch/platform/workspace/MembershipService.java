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
}
