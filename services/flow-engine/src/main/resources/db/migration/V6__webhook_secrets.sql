-- 013 slice 3: each workspace's secret for signing its Webhook calls (X-Hatch-Signature-256). One row per workspace,
-- made on first use. The secret is encrypted with ENGINE_ENCRYPTION_KEY (AES-256-GCM), so the database alone never gives
-- it away. Rotating replaces it in place.
CREATE TABLE webhook_secrets (
    id UUID PRIMARY KEY,
    workspace_id UUID NOT NULL UNIQUE CHECK (workspace_id <> '00000000-0000-0000-0000-000000000000'),
    secret_encrypted TEXT NOT NULL,
    created_at TIMESTAMPTZ NOT NULL,
    rotated_at TIMESTAMPTZ
);
