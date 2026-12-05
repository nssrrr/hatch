-- Users are created on their first sign-in, from their Keycloak token. Keycloak owns credentials; we keep a profile copy.
CREATE TABLE users (
    id UUID PRIMARY KEY,
    keycloak_id VARCHAR(64) NOT NULL UNIQUE,
    name VARCHAR(200) NOT NULL,
    email VARCHAR(320) NOT NULL,
    created_at TIMESTAMPTZ NOT NULL
);

-- A workspace is a tenant: one business, its bots, chats and templates
CREATE TABLE workspaces (
    id UUID PRIMARY KEY,
    name VARCHAR(200) NOT NULL,
    created_at TIMESTAMPTZ NOT NULL
);

CREATE TABLE workspace_members (
    workspace_id UUID NOT NULL REFERENCES workspaces (id),
    user_id UUID NOT NULL REFERENCES users (id),
    role VARCHAR(20) NOT NULL CHECK (role IN ('OWNER', 'MEMBER')),
    joined_at TIMESTAMPTZ NOT NULL,
    PRIMARY KEY (workspace_id, user_id)
);

-- "Which workspaces does this user belong to?" runs on every sign-in and every membership check
CREATE INDEX workspace_members_user_id ON workspace_members (user_id);
