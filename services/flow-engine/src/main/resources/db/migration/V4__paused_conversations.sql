-- 012: chats a person from the business's team has, where bots stay quiet. One row per contact and number, set by a bot
-- handing the chat over (and, from 012 slice 2, by an agent taking over or handing back). A row is never deleted:
-- handing back sets paused to false. changed_at is the time of the event that last changed it, so an older event that
-- arrives late changes nothing.
CREATE TABLE paused_conversations (
    id UUID PRIMARY KEY,
    workspace_id UUID NOT NULL CHECK (workspace_id <> '00000000-0000-0000-0000-000000000000'),
    phone_number_id VARCHAR(255) NOT NULL,
    contact_wa_id VARCHAR(255) NOT NULL,
    paused BOOLEAN NOT NULL,
    changed_at TIMESTAMPTZ NOT NULL,
    UNIQUE (workspace_id, phone_number_id, contact_wa_id)
);
