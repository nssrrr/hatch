-- The workspace's badges (015): each earned once, so UNIQUE (workspace_id, badge).
CREATE TABLE badges (
    id UUID PRIMARY KEY,
    workspace_id UUID NOT NULL REFERENCES workspaces (id),
    badge VARCHAR(40) NOT NULL,
    earned_at TIMESTAMPTZ NOT NULL,
    UNIQUE (workspace_id, badge)
);

-- Badges for what workspaces had already done, from what platform-service can prove (decisions.md, 2026-12-12). No feed
-- items for these: they are history, not news. Days in activity_counts are UTC, so a day counts from its UTC midnight.
-- Replies and templates sent from the inbox are inbox-service's history, so those two badges are earned from now on.
INSERT INTO badges (id, workspace_id, badge, earned_at)
SELECT gen_random_uuid(), workspace_id, 'FIRST_BOT_LIVE', min(published_at) FROM flow_versions GROUP BY workspace_id;

INSERT INTO badges (id, workspace_id, badge, earned_at)
SELECT gen_random_uuid(), workspace_id, 'FIRST_MESSAGE', min(at)
FROM (
    SELECT workspace_id, occurred_at AS at FROM activity_items WHERE kind = 'FIRST_MESSAGE'
    UNION ALL
    SELECT workspace_id, day::timestamp AT TIME ZONE 'UTC' FROM activity_counts WHERE messages_received > 0
) firsts
GROUP BY workspace_id;

-- A customer's message can only arrive through a connected number, and numbers connected before 014 left no feed item
INSERT INTO badges (id, workspace_id, badge, earned_at)
SELECT gen_random_uuid(), workspace_id, 'NUMBER_CONNECTED', min(at)
FROM (
    SELECT workspace_id, occurred_at AS at FROM activity_items WHERE kind = 'NUMBER_CONNECTED'
    UNION ALL
    SELECT workspace_id, earned_at FROM badges WHERE badge = 'FIRST_MESSAGE'
) connections
GROUP BY workspace_id;

INSERT INTO badges (id, workspace_id, badge, earned_at)
SELECT gen_random_uuid(), workspace_id, 'FIRST_BOT_CHAT', min(day)::timestamp AT TIME ZONE 'UTC' FROM activity_counts WHERE runs_completed > 0 GROUP BY workspace_id;

INSERT INTO badges (id, workspace_id, badge, earned_at)
SELECT gen_random_uuid(), workspace_id, 'HUNDRED_MESSAGES', min(occurred_at) FROM activity_items WHERE kind = 'MESSAGES_MILESTONE' AND (details ->> 'count')::int >= 100 GROUP BY workspace_id;
