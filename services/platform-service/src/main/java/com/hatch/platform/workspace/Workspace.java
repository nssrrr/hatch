package com.hatch.platform.workspace;

import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.Instant;
import java.util.UUID;

// A tenant: one business, with its bots, chats and templates. Not itself tenant-scoped: it is the tenant.
@Entity
@Table(name = "workspaces")
public class Workspace {

    @Id
    private UUID id;
    private String name;
    private Instant createdAt;

    protected Workspace() {
    }

    private Workspace(String name) {
        this.id = UUID.randomUUID();
        this.name = name;
        this.createdAt = Instant.now();
    }

    public static Workspace create(String name) {
        return new Workspace(name);
    }

    public UUID getId() {
        return id;
    }

    public String getName() {
        return name;
    }
}
