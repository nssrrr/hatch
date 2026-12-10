-- Who wrote an outgoing message (009): an agent in the inbox, or a bot. Null for the customer's own messages.
-- Every outgoing message so far is an agent's reply.
ALTER TABLE messages ADD COLUMN sender VARCHAR(8) CHECK (sender IN ('AGENT', 'BOT'));
UPDATE messages SET sender = 'AGENT' WHERE direction = 'OUTGOING';
