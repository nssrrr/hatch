-- The choices a bot's interactive message offered (011): the titles of its buttons, in order, for the chat to show
-- under the bubble. Null for any other message.
ALTER TABLE messages ADD COLUMN choices JSONB;
