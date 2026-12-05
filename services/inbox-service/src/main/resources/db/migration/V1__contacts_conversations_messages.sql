-- The inbox's first tables. Every one carries workspace_id, filled and filtered by Hibernate's @TenantId.
-- workspace_id has no foreign key because workspaces live in platform-service. The check refuses the "no workspace" ID,
-- so a write outside a workspace fails instead of creating a row nobody can see.

-- Someone who messaged one of the workspace's numbers, keyed by their WhatsApp ID (the number, digits only).
-- The same person messaging two workspaces is two contacts: workspaces never share data.
CREATE TABLE contacts (
    id UUID PRIMARY KEY,
    workspace_id UUID NOT NULL CHECK (workspace_id <> '00000000-0000-0000-0000-000000000000'),
    wa_id VARCHAR(32) NOT NULL,
    name VARCHAR(200),
    UNIQUE (workspace_id, wa_id)
);

-- One chat between a contact and one of the workspace's numbers. last_incoming_at is for the 24-hour window (005).
CREATE TABLE conversations (
    id UUID PRIMARY KEY,
    workspace_id UUID NOT NULL CHECK (workspace_id <> '00000000-0000-0000-0000-000000000000'),
    contact_id UUID NOT NULL REFERENCES contacts (id),
    phone_number_id VARCHAR(64) NOT NULL,
    last_message_at TIMESTAMPTZ NOT NULL,
    last_incoming_at TIMESTAMPTZ,
    UNIQUE (contact_id, phone_number_id)
);

CREATE INDEX conversations_workspace_newest ON conversations (workspace_id, last_message_at DESC);

-- wamid is Meta's ID for the message and unique across all of Meta, so it's the dedupe key.
-- sent_at is Meta's timestamp: the inbox orders by it, not by when the message reached us.
CREATE TABLE messages (
    id UUID PRIMARY KEY,
    workspace_id UUID NOT NULL CHECK (workspace_id <> '00000000-0000-0000-0000-000000000000'),
    conversation_id UUID NOT NULL REFERENCES conversations (id),
    wamid VARCHAR(255) NOT NULL UNIQUE,
    direction VARCHAR(16) NOT NULL CHECK (direction IN ('INCOMING', 'OUTGOING')),
    type VARCHAR(32) NOT NULL,
    text TEXT,
    sent_at TIMESTAMPTZ NOT NULL
);

CREATE INDEX messages_conversation_sent_at ON messages (conversation_id, sent_at);
