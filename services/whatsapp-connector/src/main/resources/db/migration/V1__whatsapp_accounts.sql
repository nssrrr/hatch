-- A WhatsApp Business number a workspace connected. The access token is stored encrypted (AES-256-GCM, see TokenCipher)
-- and never leaves this service. A number belongs to one workspace only: Meta's webhooks for it must land in one place.
-- workspace_id has no foreign key because workspaces live in platform-service. The check refuses the "no workspace" ID,
-- so a write outside a workspace request fails instead of creating a row nobody can see.
CREATE TABLE whatsapp_accounts (
    id UUID PRIMARY KEY,
    workspace_id UUID NOT NULL CHECK (workspace_id <> '00000000-0000-0000-0000-000000000000'),
    phone_number_id VARCHAR(64) NOT NULL UNIQUE,
    waba_id VARCHAR(64) NOT NULL,
    display_number VARCHAR(32) NOT NULL,
    verified_name VARCHAR(200) NOT NULL,
    access_token_encrypted TEXT NOT NULL,
    connected_at TIMESTAMPTZ NOT NULL
);

CREATE INDEX whatsapp_accounts_workspace_id ON whatsapp_accounts (workspace_id);
