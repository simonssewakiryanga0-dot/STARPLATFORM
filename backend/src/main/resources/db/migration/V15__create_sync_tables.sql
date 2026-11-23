-- ============================================================================
-- V15: Offline Synchronization Operation Ledger (STAR-API-001 Section 25 + RLS)
-- Guarantees idempotent offline replay and prevents cross-school sync leakage.
-- ============================================================================

CREATE TABLE sync_operations (
    id                  UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    institution_id      UUID NOT NULL REFERENCES institutions(id) ON DELETE CASCADE,
    user_id             UUID NOT NULL REFERENCES users(id) ON DELETE CASCADE,
    batch_id            UUID NOT NULL,
    client_operation_id VARCHAR(120) NOT NULL,
    entity_type         VARCHAR(80) NOT NULL,
    operation_type      VARCHAR(40) NOT NULL,
    payload             JSONB NOT NULL DEFAULT '{}'::jsonb,
    client_timestamp    TIMESTAMPTZ NOT NULL,
    server_status       VARCHAR(30) NOT NULL DEFAULT 'APPLIED',
    conflict_reason     TEXT,
    processed_at        TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    CONSTRAINT uq_sync_operations_inst_client_op UNIQUE (institution_id, client_operation_id),
    CONSTRAINT chk_sync_operations_status CHECK (server_status IN ('APPLIED', 'DUPLICATE_IGNORED', 'CONFLICT', 'REJECTED'))
);

CREATE INDEX idx_sync_operations_inst_processed ON sync_operations (institution_id, processed_at DESC);
CREATE INDEX idx_sync_operations_batch ON sync_operations (institution_id, batch_id);

-- PostgreSQL Row-Level Security
ALTER TABLE sync_operations ENABLE ROW LEVEL SECURITY;
ALTER TABLE sync_operations FORCE ROW LEVEL SECURITY;
CREATE POLICY rls_sync_operations_tenant ON sync_operations
    USING (app_is_super_admin() OR institution_id = app_current_institution_id())
    WITH CHECK (app_is_super_admin() OR institution_id = app_current_institution_id());
