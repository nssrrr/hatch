-- A flow is a bot as the business designs it in the builder. definition is the draft, saved as they edit, in the JSON
-- shape of com.hatch.events.flow.FlowDefinition. Publishing (009 slice 2) copies it into a version that never changes;
-- live_version says which version the engine runs, and is null while the bot is off.
CREATE TABLE flows (
    id UUID PRIMARY KEY,
    workspace_id UUID NOT NULL REFERENCES workspaces (id),
    name VARCHAR(100) NOT NULL,
    definition JSONB NOT NULL,
    live_version INTEGER,
    created_at TIMESTAMPTZ NOT NULL,
    updated_at TIMESTAMPTZ NOT NULL
);

-- The Flows page lists a workspace's flows, most recently edited first
CREATE INDEX flows_workspace_id_updated_at ON flows (workspace_id, updated_at DESC);
