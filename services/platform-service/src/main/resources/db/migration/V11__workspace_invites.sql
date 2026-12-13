-- An invite to join a workspace (017). The owner shares a one-time link; only the SHA-256 of its token is kept (hex), so a
-- leaked row can't be turned back into a working link. email is lower-cased. One pending invite per address per workspace:
-- inviting the address again gives the same row a new token. Accepting or revoking deletes the row.
CREATE TABLE workspace_invites (
    id UUID PRIMARY KEY,
    workspace_id UUID NOT NULL REFERENCES workspaces (id),
    email VARCHAR(320) NOT NULL,
    token_hash VARCHAR(64) NOT NULL UNIQUE,
    invited_by UUID NOT NULL REFERENCES users (id),
    created_at TIMESTAMPTZ NOT NULL,
    expires_at TIMESTAMPTZ NOT NULL,
    UNIQUE (workspace_id, email)
);
