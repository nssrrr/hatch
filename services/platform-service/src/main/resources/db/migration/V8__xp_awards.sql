-- The workspace's XP (015): one row per award, so the total is a sum and every point can be explained ("+50: Welcome
-- Bot went live"). dedupe_key gives each award once: per bot, per number, per milestone. flow_id has no foreign key, so
-- an award outlives its bot, like activity_items.
CREATE TABLE xp_awards (
    id UUID PRIMARY KEY,
    workspace_id UUID NOT NULL REFERENCES workspaces (id),
    reason VARCHAR(40) NOT NULL,
    points INT NOT NULL CHECK (points > 0),
    flow_id UUID,
    occurred_at TIMESTAMPTZ NOT NULL,
    dedupe_key VARCHAR(200) NOT NULL,
    UNIQUE (workspace_id, dedupe_key)
);
