-- One row per time a customer's message started a flow. In 009 a run starts and ends while one message is handled, so
-- only COMPLETED and FAILED are ever committed; 010 adds WAITING for runs that wait for the customer's answer.
-- The foreign key ties a run to the exact version it ran, which the engine never deletes.
CREATE TABLE flow_runs (
    id UUID PRIMARY KEY,
    workspace_id UUID NOT NULL CHECK (workspace_id <> '00000000-0000-0000-0000-000000000000'),
    flow_id UUID NOT NULL,
    version INTEGER NOT NULL,
    phone_number_id VARCHAR(255) NOT NULL,
    contact_wa_id VARCHAR(255) NOT NULL,
    started_by_wamid VARCHAR(255) NOT NULL,
    status VARCHAR(20) NOT NULL,
    failure_reason VARCHAR(500),
    started_at TIMESTAMPTZ NOT NULL,
    ended_at TIMESTAMPTZ,
    FOREIGN KEY (workspace_id, flow_id, version) REFERENCES flow_versions (workspace_id, flow_id, version)
);

-- Incoming messages the engine has already handled, so a message.received delivered twice starts nothing the second
-- time. Not workspace-scoped, as in the connector: Meta's message ID (wamid) is unique across all of Meta.
CREATE TABLE processed_messages (
    wamid VARCHAR(255) PRIMARY KEY,
    processed_at TIMESTAMPTZ NOT NULL
);
