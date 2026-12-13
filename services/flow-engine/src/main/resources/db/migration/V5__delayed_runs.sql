-- 012 slice 3: runs that sleep on a Delay. wake_at is set only while a Delay waits; DueRuns looks for the ones that are due.
-- contact_name is kept from the message that started the run, for {{contact.name}} in the steps after a Delay, which
-- run without a customer's message.
ALTER TABLE flow_runs ADD COLUMN wake_at TIMESTAMPTZ;
ALTER TABLE flow_runs ADD COLUMN contact_name VARCHAR(255);

CREATE INDEX flow_runs_due ON flow_runs (wake_at) WHERE status = 'WAITING' AND wake_at IS NOT NULL;
