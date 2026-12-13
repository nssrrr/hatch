package com.hatch.platform.team;

import com.hatch.platform.activity.ActivityService;
import com.hatch.platform.tenancy.WorkspaceScope;
import com.hatch.platform.user.User;
import com.hatch.platform.user.UserRepository;
import com.hatch.platform.workspace.MembershipService;
import com.hatch.platform.workspace.Workspace;
import com.hatch.platform.workspace.WorkspaceMember;
import com.hatch.platform.workspace.WorkspaceMemberId;
import com.hatch.platform.workspace.WorkspaceMemberRepository;
import com.hatch.platform.workspace.WorkspaceRepository;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.UUID;
import java.util.regex.Pattern;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;

// Inviting people into a workspace, and joining one from an invite link (decisions.md, 2026-12-13). An invite belongs to its
// workspace (@TenantId), but whoever opens the link isn't in that workspace yet. So lookup and accept first find it with
// the one cross-workspace read, then do the rest inside that workspace's scope, which wins over their own X-Workspace-Id.
@Service
public class InviteService {

    private static final int MAX_EMAIL_LENGTH = 320;

    // Enough to catch a typo or a name typed by mistake. Whether the address is real shows when someone signs in with it.
    private static final Pattern EMAIL = Pattern.compile("[^@\\s]+@[^@\\s]+\\.[^@\\s]+");

    private final InviteRepository invites;
    private final UserRepository users;
    private final WorkspaceRepository workspaces;
    private final WorkspaceMemberRepository members;
    private final MembershipService memberships;
    private final ActivityService activity;
    private final TransactionTemplate transactions;

    InviteService(InviteRepository invites, UserRepository users, WorkspaceRepository workspaces, WorkspaceMemberRepository members, MembershipService memberships, ActivityService activity, TransactionTemplate transactions) {
        this.invites = invites;
        this.users = users;
        this.workspaces = workspaces;
        this.members = members;
        this.memberships = memberships;
        this.activity = activity;
        this.transactions = transactions;
    }

    // Inviting an address again gives its invite a new link, and the old one stops working
    @Transactional
    public NewInviteDto create(UUID workspaceId, String keycloakId, String rawEmail) {
        memberships.requireOwner(keycloakId, workspaceId);
        String email = normalized(rawEmail);
        if (members.hasMemberWithEmail(workspaceId, email)) throw new AlreadyOnTeamException(email, workspaceId);
        User inviter = userWithKeycloakId(keycloakId);
        Instant now = Instant.now();
        String token = InviteToken.generate();
        Invite invite = invites.findByEmail(email).orElseGet(() -> Invite.forEmail(email));
        invite.issueLink(InviteToken.hashOf(token), inviter.getId(), now);
        invites.save(invite);
        return new NewInviteDto(InviteDto.from(invite, inviter.getName(), now), token);
    }

    // The current workspace's invites, expired ones included, newest first
    @Transactional(readOnly = true)
    public List<InviteDto> pending() {
        Instant now = Instant.now();
        List<InviteDto> pending = new ArrayList<>();
        for (InviteWithInviterName row : invites.findNewestFirst()) pending.add(InviteDto.from(row.invite(), row.invitedBy(), now));
        return pending;
    }

    // Another workspace's invite is hidden by the tenant filter, so it's a 404 like one that's been used or revoked already
    @Transactional
    public void revoke(UUID workspaceId, String keycloakId, UUID inviteId) {
        memberships.requireOwner(keycloakId, workspaceId);
        Invite invite = invites.findById(inviteId).orElseThrow(() -> new InviteNotFoundException(inviteId));
        invites.delete(invite);
    }

    public InvitePreviewDto lookup(String token) {
        String tokenHash = InviteToken.hashOf(token);
        UUID workspaceId = workspaceOfInvite(tokenHash);
        return WorkspaceScope.call(workspaceId, () -> transactions.execute((status) -> preview(workspaceId, tokenHash)));
    }

    // Someone who is already a member just gets the workspace back. Either way the invite is used up.
    public JoinedWorkspaceDto accept(String token, String keycloakId, String signedInEmail, boolean emailConfirmed) {
        String tokenHash = InviteToken.hashOf(token);
        UUID workspaceId = workspaceOfInvite(tokenHash);
        return WorkspaceScope.call(workspaceId, () -> transactions.execute((status) -> join(workspaceId, tokenHash, keycloakId, signedInEmail, emailConfirmed)));
    }

    private InvitePreviewDto preview(UUID workspaceId, String tokenHash) {
        Invite invite = usableInvite(tokenHash);
        String inviterName = users.findById(invite.invitedBy()).map(User::getName).orElseThrow(() -> new IllegalStateException("Invite " + invite.id() + " names a user who doesn't exist"));
        return new InvitePreviewDto(workspaceWithId(workspaceId).getName(), inviterName, invite.email(), invite.expiresAt());
    }

    private JoinedWorkspaceDto join(UUID workspaceId, String tokenHash, String keycloakId, String signedInEmail, boolean emailConfirmed) {
        Invite invite = usableInvite(tokenHash);
        if (!emailConfirmed) throw new EmailNotConfirmedException(invite.id());
        if (!invite.isFor(signedInEmail)) throw new InviteForSomeoneElseException(invite.id(), invite.email());
        Workspace workspace = workspaceWithId(workspaceId);
        User user = userWithKeycloakId(keycloakId);
        addToTeam(workspace, user, invite.id(), keycloakId);
        invites.delete(invite);
        return new JoinedWorkspaceDto(workspaceId, workspace.getName());
    }

    // The feed item is in the same transaction as the membership, so the feed never shows a join that rolled back
    private void addToTeam(Workspace workspace, User user, UUID inviteId, String keycloakId) {
        if (members.existsById(new WorkspaceMemberId(workspace.getId(), user.getId()))) return;
        members.save(WorkspaceMember.member(workspace, user));
        activity.memberJoined(inviteId, keycloakId, Instant.now());
    }

    private UUID workspaceOfInvite(String tokenHash) {
        return invites.findWorkspaceIdByTokenHashAcrossWorkspaces(tokenHash).orElseThrow(InviteNotFoundException::new);
    }

    // Found again inside the workspace's scope: it may have been used or replaced since the cross-workspace read
    private Invite usableInvite(String tokenHash) {
        Invite invite = invites.findByTokenHash(tokenHash).orElseThrow(InviteNotFoundException::new);
        if (invite.isExpired(Instant.now())) throw new InviteExpiredException(invite.id());
        return invite;
    }

    private Workspace workspaceWithId(UUID workspaceId) {
        return workspaces.findById(workspaceId).orElseThrow(() -> new IllegalStateException("Workspace " + workspaceId + " doesn't exist"));
    }

    // The app calls /api/me before anything else, so everyone signed in has a user row
    private User userWithKeycloakId(String keycloakId) {
        return users.findByKeycloakId(keycloakId).orElseThrow(() -> new IllegalStateException("No user for Keycloak ID " + keycloakId));
    }

    private static String normalized(String rawEmail) {
        String email = rawEmail == null ? "" : rawEmail.strip().toLowerCase(Locale.ROOT);
        if (email.length() > MAX_EMAIL_LENGTH) throw new InvalidInviteException("That email address is too long.");
        if (!EMAIL.matcher(email).matches()) throw new InvalidInviteException("Enter an email address, like sara@example.com.");
        return email;
    }
}
