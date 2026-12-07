-- Replies from the inbox (005). A reply has no wamid until Meta accepts it. wamid stays unique: Postgres allows any number of NULLs.
ALTER TABLE messages ALTER COLUMN wamid DROP NOT NULL;

-- Only outgoing messages have a status. It only ever moves forward, except to FAILED.
ALTER TABLE messages ADD COLUMN status VARCHAR(16) CHECK (status IN ('SENDING', 'SENT', 'DELIVERED', 'READ', 'FAILED'));

-- Who replied: their Keycloak user ID, and their name at the time, copied because users live in Keycloak.
ALTER TABLE messages ADD COLUMN sent_by VARCHAR(64);
ALTER TABLE messages ADD COLUMN sent_by_name VARCHAR(200);
