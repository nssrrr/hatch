package com.hatch.platform.team;

import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;

// Scoped to the current workspace by @TenantId on Invite, except the method named "...AcrossWorkspaces".
interface InviteRepository extends JpaRepository<Invite, UUID> {

    Optional<Invite> findByEmail(String email);

    Optional<Invite> findByTokenHash(String tokenHash);

    // Users aren't workspace data, so the join on them adds only a name
    @Query("select new com.hatch.platform.team.InviteWithInviterName(i, u.name) from Invite i join User u on u.id = i.invitedBy order by i.createdAt desc")
    List<InviteWithInviterName> findNewestFirst();

    // Native SQL on purpose: Hibernate's @TenantId filter doesn't apply to it. Someone opening an invite link isn't in its
    // workspace yet, so this is how InviteService finds which workspace to work in (decisions.md, 2026-12-05).
    @Query(value = "SELECT workspace_id FROM workspace_invites WHERE token_hash = :tokenHash", nativeQuery = true)
    Optional<UUID> findWorkspaceIdByTokenHashAcrossWorkspaces(String tokenHash);
}
