-- The workspace's copy of its WhatsApp Business Accounts' message templates (007). Templates belong to a business account
-- (WABA), not a number; a workspace sees those of every WABA it has a number from. Synced from Meta on request, and kept
-- current by Meta's template status webhooks.
-- components is Meta's own components array (header, body, footer, buttons and their examples), stored as Meta sent it:
-- it has many variants, and sending a template needs its exact structure.
CREATE TABLE templates (
    id UUID PRIMARY KEY,
    workspace_id UUID NOT NULL CHECK (workspace_id <> '00000000-0000-0000-0000-000000000000'),
    waba_id VARCHAR(64) NOT NULL,
    meta_template_id VARCHAR(64) NOT NULL,
    name VARCHAR(512) NOT NULL,
    language VARCHAR(16) NOT NULL,
    category VARCHAR(32) NOT NULL,
    status VARCHAR(32) NOT NULL,
    rejected_reason VARCHAR(64),
    components JSONB NOT NULL,
    synced_at TIMESTAMPTZ NOT NULL,
    status_changed_at TIMESTAMPTZ,
    UNIQUE (workspace_id, meta_template_id)
);
