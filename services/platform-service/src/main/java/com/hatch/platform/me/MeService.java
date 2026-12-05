package com.hatch.platform.me;

import com.hatch.platform.user.User;
import com.hatch.platform.user.UserRepository;
import com.hatch.platform.workspace.Workspace;
import com.hatch.platform.workspace.WorkspaceMember;
import com.hatch.platform.workspace.WorkspaceMemberRepository;
import com.hatch.platform.workspace.WorkspaceRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class MeService {

    private final UserRepository users;
    private final WorkspaceRepository workspaces;
    private final WorkspaceMemberRepository members;

    public MeService(UserRepository users, WorkspaceRepository workspaces, WorkspaceMemberRepository members) {
        this.users = users;
        this.workspaces = workspaces;
        this.members = members;
    }

    // Keycloak owns the account, so we register a user the first time we see their token, never earlier
    @Transactional
    public MeDto findOrRegister(SignedInUser signedIn) {
        User user = users.findByKeycloakId(signedIn.keycloakId()).orElseGet(() -> register(signedIn));
        user.refreshProfile(signedIn.name(), signedIn.email());
        return new MeDto(user.getId(), user.getName(), user.getEmail(), members.findWorkspacesOf(user.getId()));
    }

    private User register(SignedInUser signedIn) {
        User user = users.save(User.register(signedIn.keycloakId(), signedIn.name(), signedIn.email()));
        Workspace workspace = workspaces.save(Workspace.create(personalWorkspaceName(signedIn)));
        members.save(WorkspaceMember.owner(workspace, user));
        return user;
    }

    private static String personalWorkspaceName(SignedInUser signedIn) {
        String firstName = signedIn.givenName() == null ? signedIn.name() : signedIn.givenName();
        return firstName + "'s workspace";
    }
}
