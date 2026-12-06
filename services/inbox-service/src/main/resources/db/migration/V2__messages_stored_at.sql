-- Meta's timestamps are whole seconds, so two quick messages share a sent_at. stored_at (when Hatch stored the message,
-- to the microsecond) breaks the tie: the chat orders by sent_at, then stored_at. Existing rows get the migration's time.
ALTER TABLE messages ADD COLUMN stored_at TIMESTAMPTZ NOT NULL DEFAULT now();

DROP INDEX messages_conversation_sent_at;
CREATE INDEX messages_conversation_order ON messages (conversation_id, sent_at, stored_at);
