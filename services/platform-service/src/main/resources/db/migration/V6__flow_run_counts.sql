-- How many chats each bot has finished (014), for the feed's bot milestones. Moved by flow.run.completed; flow_id has
-- no foreign key, like activity_items, so the count outlives the bot.
CREATE TABLE flow_run_counts (
    id UUID PRIMARY KEY,
    workspace_id UUID NOT NULL REFERENCES workspaces (id),
    flow_id UUID NOT NULL,
    runs_completed INTEGER NOT NULL DEFAULT 0,
    UNIQUE (workspace_id, flow_id)
);
