-- The engine's own copy of every published flow version, from flow.published, so it never calls platform-service to run
-- a flow. definition is com.hatch.events.flow.FlowDefinition as JSON. live says whether new runs start from this version:
-- at most one version per flow is live, and none while the flow is turned off.
-- workspace_id has no foreign key because workspaces live in platform-service. The check refuses the "no workspace" ID,
-- so a write outside a workspace fails instead of creating a row nobody can see.
CREATE TABLE flow_versions (
    id UUID PRIMARY KEY,
    workspace_id UUID NOT NULL CHECK (workspace_id <> '00000000-0000-0000-0000-000000000000'),
    flow_id UUID NOT NULL,
    version INTEGER NOT NULL,
    name VARCHAR(100) NOT NULL,
    definition JSONB NOT NULL,
    published_at TIMESTAMPTZ NOT NULL,
    live BOOLEAN NOT NULL,
    UNIQUE (workspace_id, flow_id, version)
);
