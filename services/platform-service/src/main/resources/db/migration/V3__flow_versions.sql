-- Publishing a flow copies its draft into a new version, numbered from 1 per flow. A version never changes after that:
-- it's exactly what flow.published sent to the engine. flows.live_version says which one is live.
-- published_by is the Keycloak user ID (the token's sub) of whoever pressed Publish.
CREATE TABLE flow_versions (
    id UUID PRIMARY KEY,
    workspace_id UUID NOT NULL REFERENCES workspaces (id),
    flow_id UUID NOT NULL REFERENCES flows (id),
    version INTEGER NOT NULL,
    definition JSONB NOT NULL,
    published_at TIMESTAMPTZ NOT NULL,
    published_by VARCHAR(255) NOT NULL,
    UNIQUE (flow_id, version)
);
