-- 012: who has the chat. BOT while bots may answer, TEAM once a bot handed it over (or, from 012 slice 2, an agent took
-- it). The handover's bot, note and time are kept for the chat's banner. handled_by_changed_at is the time of the event
-- that last changed handled_by, so an older event that arrives late changes nothing, as in flow-engine.
ALTER TABLE conversations ADD COLUMN handled_by VARCHAR(10) NOT NULL DEFAULT 'BOT';
ALTER TABLE conversations ADD COLUMN handled_by_changed_at TIMESTAMPTZ;
ALTER TABLE conversations ADD COLUMN handed_over_by_flow VARCHAR(255);
ALTER TABLE conversations ADD COLUMN handover_note VARCHAR(500);
ALTER TABLE conversations ADD COLUMN handed_over_at TIMESTAMPTZ;
