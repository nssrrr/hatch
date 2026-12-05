-- Test-only table (src/test, never shipped): proves the @TenantId mechanism before any real workspace-scoped table exists
CREATE TABLE tenant_probes (
    id UUID PRIMARY KEY,
    workspace_id UUID NOT NULL,
    label VARCHAR(100) NOT NULL
);
