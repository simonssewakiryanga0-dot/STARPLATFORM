-- ============================================================================
-- STAR PLATFORM — Stage 1 Payments Upgrade (V19)
-- 1. `subscription_payments`: Tenant-isolated SaaS subscription billing ledger
--    for Schools paying STAR PLATFORM (with Forced RLS & idempotency).
-- 2. `student_payments` extensions: `payer_role` (PARENT / STUDENT / ADMIN)
--    and `payer_phone` so Students can pay their own fees alongside Parents.
-- ============================================================================

CREATE TABLE IF NOT EXISTS subscription_payments (
    id                   UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    institution_id       UUID NOT NULL REFERENCES institutions(id) ON DELETE CASCADE,
    subscription_id      UUID REFERENCES subscriptions(id) ON DELETE SET NULL,
    subscription_plan_id UUID NOT NULL REFERENCES subscription_plans(id) ON DELETE RESTRICT,
    amount_ugx           NUMERIC(14, 2) NOT NULL,
    currency_code        CHAR(3) NOT NULL DEFAULT 'UGX',
    payment_method       VARCHAR(40) NOT NULL,
    payer_phone          VARCHAR(30),
    payment_status       VARCHAR(30) NOT NULL DEFAULT 'COMPLETED',
    provider_reference   VARCHAR(120),
    idempotency_key      VARCHAR(128) NOT NULL,
    receipt_number       VARCHAR(80) NOT NULL,
    paid_by              UUID REFERENCES users(id) ON DELETE SET NULL,
    notes                TEXT,
    paid_at              TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    created_at           TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    CONSTRAINT uq_subscription_payments_idempotency UNIQUE (idempotency_key),
    CONSTRAINT uq_subscription_payments_receipt UNIQUE (receipt_number),
    CONSTRAINT chk_subscription_payments_amount CHECK (amount_ugx > 0),
    CONSTRAINT chk_subscription_payments_method CHECK (payment_method IN (
        'MTN_MOMO', 'AIRTEL_MONEY', 'CARD', 'BANK_TRANSFER', 'MOBILE_MONEY', 'ONLINE', 'CASH'
    )),
    CONSTRAINT chk_subscription_payments_status CHECK (payment_status IN (
        'PENDING', 'COMPLETED', 'FAILED', 'REVERSED'
    ))
);

CREATE INDEX IF NOT EXISTS idx_subscription_payments_inst_paid
    ON subscription_payments (institution_id, paid_at DESC);

CREATE INDEX IF NOT EXISTS idx_subscription_payments_plan
    ON subscription_payments (subscription_plan_id);

ALTER TABLE subscription_payments ENABLE ROW LEVEL SECURITY;
ALTER TABLE subscription_payments FORCE ROW LEVEL SECURITY;

DROP POLICY IF EXISTS rls_subscription_payments_tenant ON subscription_payments;
CREATE POLICY rls_subscription_payments_tenant ON subscription_payments
    USING (app_is_super_admin() OR institution_id = app_current_institution_id())
    WITH CHECK (app_is_super_admin() OR institution_id = app_current_institution_id());

-- Extend student_payments for Student self-payment attribution alongside Parents
ALTER TABLE student_payments
    ADD COLUMN IF NOT EXISTS payer_role  VARCHAR(20) NOT NULL DEFAULT 'PARENT',
    ADD COLUMN IF NOT EXISTS payer_phone VARCHAR(30);

ALTER TABLE student_payments
    DROP CONSTRAINT IF EXISTS chk_student_payments_payer_role;

ALTER TABLE student_payments
    ADD CONSTRAINT chk_student_payments_payer_role
        CHECK (payer_role IN ('PARENT', 'STUDENT', 'ADMIN'));
