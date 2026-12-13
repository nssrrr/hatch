package com.hatch.platform.workspace;

import com.hatch.platform.user.User;
import jakarta.persistence.EmbeddedId;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Table;
import java.time.Instant;

@Entity
@Table(name = "workspace_members")
public class WorkspaceMember {

    @EmbeddedId
    private WorkspaceMemberId id;

    @Enumerated(EnumType.STRING)
    private Role role;

    private Instant joinedAt;

    protected WorkspaceMember() {
    }

    private WorkspaceMember(Workspace workspace, User user, Role role) {
        this.id = new WorkspaceMemberId(workspace.getId(), user.getId());
        this.role = role;
        this.joinedAt = Instant.now();
    }

    public static WorkspaceMember owner(Workspace workspace, User user) {
        return new WorkspaceMember(workspace, user, Role.OWNER);
    }

    // Someone who joined from an invite
    public static WorkspaceMember member(Workspace workspace, User user) {
        return new WorkspaceMember(workspace, user, Role.MEMBER);
    }

    public boolean isOwner() {
        return role == Role.OWNER;
    }
}
