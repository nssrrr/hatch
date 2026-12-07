-- Messages Hatch sent through Meta (005), keyed by the sender's message ID from message.send. A message.send delivered
-- twice finds its row and isn't sent again. wamid is Meta's ID for the message, which its status webhooks refer to.
CREATE TABLE sent_messages (
    message_id UUID PRIMARY KEY,
    workspace_id UUID NOT NULL CHECK (workspace_id <> '00000000-0000-0000-0000-000000000000'),
    wamid VARCHAR(255) NOT NULL UNIQUE,
    sent_at TIMESTAMPTZ NOT NULL
);
