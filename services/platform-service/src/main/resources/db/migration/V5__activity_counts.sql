-- Counts behind the feed's milestones and the dashboard's numbers (014): one row per workspace per UTC day, moved by
-- events. runs_completed is filled from slice 3.
CREATE TABLE activity_counts (
    id UUID PRIMARY KEY,
    workspace_id UUID NOT NULL REFERENCES workspaces (id),
    day DATE NOT NULL,
    messages_received INTEGER NOT NULL DEFAULT 0,
    runs_completed INTEGER NOT NULL DEFAULT 0,
    UNIQUE (workspace_id, day)
);

-- The events already counted, so one delivered twice moves nothing twice. Not workspace data: an event ID is unique
-- across all workspaces.
CREATE TABLE processed_events (
    event_id UUID PRIMARY KEY,
    processed_at TIMESTAMPTZ NOT NULL
);
