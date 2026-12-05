package com.hatch.platform.user;

import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.Instant;
import java.util.UUID;

@Entity
@Table(name = "users")
public class User {

    @Id
    private UUID id;
    private String keycloakId;
    private String name;
    private String email;
    private Instant createdAt;

    protected User() {
    }

    private User(String keycloakId, String name, String email) {
        this.id = UUID.randomUUID();
        this.keycloakId = keycloakId;
        this.name = name;
        this.email = email;
        this.createdAt = Instant.now();
    }

    public static User register(String keycloakId, String name, String email) {
        return new User(keycloakId, name, email);
    }

    // Keycloak owns the profile. Our copy follows it on every sign-in; Hibernate only writes when something changed.
    public void refreshProfile(String name, String email) {
        this.name = name;
        this.email = email;
    }

    public UUID getId() {
        return id;
    }

    public String getName() {
        return name;
    }

    public String getEmail() {
        return email;
    }
}
