-- ============================================================================
-- STAR PLATFORM — Phase 4 (Step 5): Parent Fee Payments, Provider References & Idempotency
-- Extends `student_payments` with parent attribution, provider reference,
-- payment status, and a tenant-scoped unique idempotency key to prevent
-- duplicate submissions on retries or double-clicks.
-- ============================================================================

ALTER TABLE student_payments
    ADD COLUMN IF NOT EXISTS parent_user_id     UUID REFERENCES users(id) ON DELETE SET NULL,
    ADD COLUMN IF NOT EXISTS provider_reference VARCHAR(120),
    ADD COLUMN IF NOT EXISTS payment_status     VARCHAR(30) NOT NULL DEFAULT 'COMPLETED',
    ADD COLUMN IF NOT EXISTS idempotency_key    VARCHAR(128);

ALTER TABLE student_payments
    DROP CONSTRAINT IF EXISTS chk_student_payments_status;

ALTER TABLE student_payments
    ADD CONSTRAINT chk_student_payments_status
        CHECK (payment_status IN ('PENDING', 'COMPLETED', 'FAILED', 'REVERSED'));

CREATE UNIQUE INDEX IF NOT EXISTS uq_student_payments_inst_idempotency
    ON student_payments (institution_id, idempotency_key)
    WHERE idempotency_key IS NOT NULL;

CREATE INDEX IF NOT EXISTS idx_student_payments_inst_parent
    ON student_payments (institution_id, parent_user_id)
    WHERE parent_user_id IS NOT NULL;
