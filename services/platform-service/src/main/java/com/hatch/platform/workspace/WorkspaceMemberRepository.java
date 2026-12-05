package com.hatch.platform.workspace;

import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;

public interface WorkspaceMemberRepository extends JpaRepository<WorkspaceMember, WorkspaceMemberId> {

    // Oldest membership first, so a user's personal workspace comes first
    @Query("select new com.hatch.platform.workspace.WorkspaceSummary(w.id, w.name, m.role) from WorkspaceMember m join Workspace w on w.id = m.id.workspaceId where m.id.userId = :userId order by m.joinedAt")
    List<WorkspaceSummary> findWorkspacesOf(UUID userId);

    @Query("select m.role from WorkspaceMember m join User u on u.id = m.id.userId where u.keycloakId = :keycloakId and m.id.workspaceId = :workspaceId")
    Optional<Role> findRoleOf(String keycloakId, UUID workspaceId);
}
