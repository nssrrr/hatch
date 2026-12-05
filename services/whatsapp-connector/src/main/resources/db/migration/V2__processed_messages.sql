-- Incoming messages already published as message.received, so Meta's duplicates stop here, before any service sees them.
-- Not workspace-scoped: it's a dedupe log keyed by Meta's message ID (wamid), which is unique across all of Meta.
-- Statuses don't go in here: one message gets several statuses under the same wamid, so 005 dedupes those another way.
CREATE TABLE processed_messages (
    wamid VARCHAR(255) PRIMARY KEY,
    received_at TIMESTAMPTZ NOT NULL
);
