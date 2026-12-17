-- ============================================================================
-- STAR PLATFORM — Option C: Flutterwave v3 Uganda Gateway & Multi-School Subaccounts (V20)
-- 1. Adds school payout subaccount configuration on `institutions` so school
--    fee collections settle directly into each school's verified subaccount
--    while STAR PLATFORM subscriptions settle into the platform account.
-- 2. Creates `gateway_payment_intents` (with PostgreSQL Forced RLS) to track
--    the async PENDING -> COMPLETED / FAILED lifecycle with idempotency.
-- 3. Creates `payment_webhook_events` for replay-protected webhook auditing.
-- ============================================================================

ALTER TABLE institutions
    ADD COLUMN IF NOT EXISTS flutterwave_subaccount_id VARCHAR(120),
    ADD COLUMN IF NOT EXISTS settlement_bank_name      VARCHAR(120),
    ADD COLUMN IF NOT EXISTS settlement_account_masked VARCHAR(60),
    ADD COLUMN IF NOT EXISTS platform_fee_percent      NUMERIC(5, 2) NOT NULL DEFAULT 0.00;

ALTER TABLE institutions
    DROP CONSTRAINT IF EXISTS chk_institutions_platform_fee_pct;

ALTER TABLE institutions
    ADD CONSTRAINT chk_institutions_platform_fee_pct
        CHECK (platform_fee_percent >= 0.00 AND platform_fee_percent <= 25.00);

CREATE TABLE IF NOT EXISTS gateway_payment_intents (
    id                              UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    institution_id                  UUID NOT NULL REFERENCES institutions(id) ON DELETE CASCADE,
    payment_scope                   VARCHAR(30) NOT NULL,
    payer_user_id                   UUID NOT NULL REFERENCES users(id) ON DELETE CASCADE,
    payer_role                      VARCHAR(20) NOT NULL,
    student_id                      UUID REFERENCES students(id) ON DELETE SET NULL,
    invoice_id                      UUID REFERENCES student_invoices(id) ON DELETE SET NULL,
    subscription_plan_id            UUID REFERENCES subscription_plans(id) ON DELETE SET NULL,
    billing_periods                 INTEGER NOT NULL DEFAULT 1,
    provider                        VARCHAR(30) NOT NULL,
    payment_method                  VARCHAR(40) NOT NULL,
    tx_ref                          VARCHAR(120) NOT NULL,
    idempotency_key                 VARCHAR(128) NOT NULL,
    amount_ugx                      NUMERIC(14, 2) NOT NULL,
    currency_code                   CHAR(3) NOT NULL DEFAULT 'UGX',
    payer_phone                     VARCHAR(30),
    payer_email                     VARCHAR(255),
    subaccount_id                   VARCHAR(120),
    platform_fee_percent            NUMERIC(5, 2) NOT NULL DEFAULT 0.00,
    status                          VARCHAR(30) NOT NULL DEFAULT 'PENDING',
    checkout_url                    TEXT,
    provider_tx_id                  VARCHAR(120),
    provider_flw_ref                VARCHAR(120),
    failure_reason                  TEXT,
    settled_student_payment_id      UUID REFERENCES student_payments(id) ON DELETE SET NULL,
    settled_subscription_payment_id UUID REFERENCES subscription_payments(id) ON DELETE SET NULL,
    webhook_verified_at             TIMESTAMPTZ,
    created_at                      TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    updated_at                      TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    CONSTRAINT uq_gateway_intents_tx_ref UNIQUE (tx_ref),
    CONSTRAINT uq_gateway_intents_idempotency UNIQUE (idempotency_key),
    CONSTRAINT chk_gateway_intents_scope CHECK (payment_scope IN ('STUDENT_FEE', 'SUBSCRIPTION')),
    CONSTRAINT chk_gateway_intents_role CHECK (payer_role IN ('SCHOOL_ADMIN', 'PARENT', 'STUDENT')),
    CONSTRAINT chk_gateway_intents_provider CHECK (provider IN ('SANDBOX', 'FLUTTERWAVE')),
    CONSTRAINT chk_gateway_intents_amount CHECK (amount_ugx > 0),
    CONSTRAINT chk_gateway_intents_status CHECK (status IN ('PENDING', 'COMPLETED', 'FAILED', 'CANCELLED', 'EXPIRED'))
);

CREATE INDEX IF NOT EXISTS idx_gateway_intents_inst_created
    ON gateway_payment_intents (institution_id, created_at DESC);

CREATE INDEX IF NOT EXISTS idx_gateway_intents_payer
    ON gateway_payment_intents (payer_user_id, created_at DESC);

CREATE INDEX IF NOT EXISTS idx_gateway_intents_status
    ON gateway_payment_intents (status);

ALTER TABLE gateway_payment_intents ENABLE ROW LEVEL SECURITY;
ALTER TABLE gateway_payment_intents FORCE ROW LEVEL SECURITY;

DROP POLICY IF EXISTS rls_gateway_payment_intents_tenant ON gateway_payment_intents;
CREATE POLICY rls_gateway_payment_intents_tenant ON gateway_payment_intents
    USING (app_is_super_admin() OR institution_id = app_current_institution_id())
    WITH CHECK (app_is_super_admin() OR institution_id = app_current_institution_id());

CREATE TABLE IF NOT EXISTS payment_webhook_events (
    id                UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    provider          VARCHAR(30) NOT NULL,
    event_key         VARCHAR(160) NOT NULL,
    event_type        VARCHAR(80),
    tx_ref            VARCHAR(120),
    provider_tx_id    VARCHAR(120),
    signature_valid   BOOLEAN NOT NULL DEFAULT FALSE,
    processing_status VARCHAR(30) NOT NULL DEFAULT 'RECEIVED',
    payload_summary   TEXT,
    received_at       TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    CONSTRAINT uq_payment_webhook_event_key UNIQUE (event_key)
);

CREATE INDEX IF NOT EXISTS idx_payment_webhook_tx_ref
    ON payment_webhook_events (tx_ref);
