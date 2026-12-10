-- 010: runs that wait for the customer's answer to an Ask question. A run keeps its answers as variables, name → text.
-- status gains WAITING, CANCELLED and EXPIRED; it has no check constraint, so the column stays as it is.
ALTER TABLE flow_runs ADD COLUMN variables JSONB NOT NULL DEFAULT '{}';
ALTER TABLE flow_runs ADD COLUMN waiting_node_id VARCHAR(255);
ALTER TABLE flow_runs ADD COLUMN waiting_since TIMESTAMPTZ;

-- One active run per contact and number, across all bots. Two messages racing to start a run can't both win: the
-- loser's transaction fails, the listener tries again, and the retry finds the run that won.
CREATE UNIQUE INDEX flow_runs_one_active_per_contact ON flow_runs (workspace_id, phone_number_id, contact_wa_id) WHERE status IN ('RUNNING', 'WAITING');
