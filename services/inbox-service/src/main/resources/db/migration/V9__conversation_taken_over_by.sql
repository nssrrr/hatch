-- The agent who took the chat (012 slice 2). Null while bots have it, or when a bot handed it over: then
-- handed_over_by_flow names the bot. handled_by_changed_at is when it was taken.
ALTER TABLE conversations ADD COLUMN taken_over_by VARCHAR(255);
