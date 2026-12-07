-- When each customer last wrote to each connected number (005). WhatsApp only allows free-form messages within 24 hours
-- of that, so the connector refuses a reply outside the window before it reaches Meta. Moved forward with each incoming
-- message, in the same transaction as its message.received.
-- One row per number and customer, since a number belongs to one workspace at a time. Disconnecting a number (not built
-- yet) must delete its windows, or the next workspace to connect it can't record its customers' messages.
CREATE TABLE customer_windows (
    id UUID PRIMARY KEY,
    workspace_id UUID NOT NULL CHECK (workspace_id <> '00000000-0000-0000-0000-000000000000'),
    phone_number_id VARCHAR(64) NOT NULL,
    wa_id VARCHAR(32) NOT NULL,
    last_incoming_at TIMESTAMPTZ NOT NULL,
    UNIQUE (phone_number_id, wa_id)
);
