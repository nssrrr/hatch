-- Why a reply wasn't sent (005 slice 2), in WhatsApp's words or ours, for the agent. Only set when status is FAILED.
-- TEXT, because Meta decides how long its explanations are.
ALTER TABLE messages ADD COLUMN failure_reason TEXT;
