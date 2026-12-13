-- The dashboard's activity feed (014): one row per thing worth telling the workspace about. It stores what happened,
-- not a sentence: the frontend writes the sentence, and a bot's name is read from flows, so a renamed bot shows its
-- current name. actor_keycloak_id is the token's sub of whoever did it, or null for things no one did (a milestone).
-- flow_id has no foreign key, so an item outlives its bot. dedupe_key makes a repeated event or milestone harmless.
CREATE TABLE activity_items (
    id UUID PRIMARY KEY,
    workspace_id UUID NOT NULL REFERENCES workspaces (id),
    kind VARCHAR(40) NOT NULL,
    occurred_at TIMESTAMPTZ NOT NULL,
    actor_keycloak_id VARCHAR(64),
    flow_id UUID,
    details JSONB NOT NULL,
    dedupe_key VARCHAR(200) NOT NULL,
    UNIQUE (workspace_id, dedupe_key)
);

CREATE INDEX activity_items_newest_first ON activity_items (workspace_id, occurred_at DESC);
