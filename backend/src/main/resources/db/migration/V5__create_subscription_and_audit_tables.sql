-- ============================================================================
-- V5: Subscription Management, Platform Settings & Audit Log Tables
-- (STAR-DBD-001 Sections 9 & 21 + Super Admin Mockups + PostgreSQL RLS)
-- ============================================================================

CREATE TABLE subscription_plans (
    id               UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    plan_name        VARCHAR(100) NOT NULL,
    plan_code        VARCHAR(50) NOT NULL,
    description      TEXT,
    price_amount     NUMERIC(12, 2) NOT NULL DEFAULT 0.00,
    currency_code    CHAR(3) NOT NULL DEFAULT 'UGX',
    billing_interval VARCHAR(30) NOT NULL,
    is_active        BOOLEAN NOT NULL DEFAULT TRUE,
    created_at       TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    CONSTRAINT uq_subscription_plans_code UNIQUE (plan_code),
    CONSTRAINT chk_subscription_plans_price CHECK (price_amount >= 0),
    CONSTRAINT chk_subscription_plans_interval CHECK (billing_interval IN ('FREE', 'MONTHLY', 'TERMLY', 'YEARLY'))
);

CREATE TABLE subscription_entitlements (
    id            UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    plan_id       UUID NOT NULL REFERENCES subscription_plans(id) ON DELETE CASCADE,
    feature_code  VARCHAR(100) NOT NULL,
    limit_value   BIGINT,
    enabled       BOOLEAN NOT NULL DEFAULT TRUE,
    configuration JSONB NOT NULL DEFAULT '{}'::jsonb,
    CONSTRAINT uq_subscription_entitlements_feature UNIQUE (plan_id, feature_code)
);

CREATE INDEX idx_subscription_entitlements_plan ON subscription_entitlements (plan_id);

CREATE TABLE subscriptions (
    id             UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    institution_id UUID NOT NULL REFERENCES institutions(id) ON DELETE CASCADE,
    plan_id        UUID NOT NULL REFERENCES subscription_plans(id) ON DELETE RESTRICT,
    status         VARCHAR(30) NOT NULL DEFAULT 'ACTIVE',
    starts_at      TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    ends_at        TIMESTAMPTZ,
    auto_renew     BOOLEAN NOT NULL DEFAULT FALSE,
    created_at     TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    CONSTRAINT chk_subscriptions_status CHECK (status IN ('TRIAL', 'ACTIVE', 'EXPIRED', 'CANCELLED'))
);

CREATE INDEX idx_subscriptions_institution_status ON subscriptions (institution_id, status);
CREATE INDEX idx_subscriptions_ends_at ON subscriptions (ends_at);

CREATE TABLE subscription_history (
    id               UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    subscription_id  UUID NOT NULL REFERENCES subscriptions(id) ON DELETE CASCADE,
    institution_id   UUID NOT NULL REFERENCES institutions(id) ON DELETE CASCADE,
    previous_plan_id UUID REFERENCES subscription_plans(id) ON DELETE SET NULL,
    new_plan_id      UUID NOT NULL REFERENCES subscription_plans(id) ON DELETE RESTRICT,
    change_reason    TEXT,
    changed_by       UUID REFERENCES users(id) ON DELETE SET NULL,
    changed_at       TIMESTAMPTZ NOT NULL DEFAULT NOW()
);

CREATE INDEX idx_subscription_history_sub ON subscription_history (subscription_id);
CREATE INDEX idx_subscription_history_inst ON subscription_history (institution_id);

CREATE TABLE audit_logs (
    id             UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    institution_id UUID REFERENCES institutions(id) ON DELETE SET NULL,
    user_id        UUID REFERENCES users(id) ON DELETE SET NULL,
    action         VARCHAR(100) NOT NULL,
    entity_type    VARCHAR(100) NOT NULL,
    entity_id      UUID,
    level          VARCHAR(20) NOT NULL DEFAULT 'INFO',
    old_values     JSONB,
    new_values     JSONB,
    reason         TEXT,
    ip_address     INET,
    created_at     TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    CONSTRAINT chk_audit_logs_level CHECK (level IN ('INFO', 'SUCCESS', 'WARNING', 'CRITICAL'))
);

CREATE INDEX idx_audit_logs_institution_created ON audit_logs (institution_id, created_at DESC);
CREATE INDEX idx_audit_logs_action ON audit_logs (action);
CREATE INDEX idx_audit_logs_level ON audit_logs (level);
CREATE INDEX idx_audit_logs_created_at ON audit_logs (created_at DESC);

CREATE TABLE platform_settings (
    id            UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    setting_key   VARCHAR(100) NOT NULL,
    setting_value JSONB NOT NULL DEFAULT '{}'::jsonb,
    updated_by    UUID REFERENCES users(id) ON DELETE SET NULL,
    updated_at    TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    CONSTRAINT uq_platform_settings_key UNIQUE (setting_key)
);

-- ============================================================================
-- Enable PostgreSQL Row-Level Security on Tenant-Owned Tables
-- ============================================================================
ALTER TABLE subscriptions ENABLE ROW LEVEL SECURITY;
ALTER TABLE subscriptions FORCE ROW LEVEL SECURITY;

CREATE POLICY rls_subscriptions_tenant ON subscriptions
    USING (app_is_super_admin() OR institution_id = app_current_institution_id())
    WITH CHECK (app_is_super_admin() OR institution_id = app_current_institution_id());

ALTER TABLE subscription_history ENABLE ROW LEVEL SECURITY;
ALTER TABLE subscription_history FORCE ROW LEVEL SECURITY;

CREATE POLICY rls_subscription_history_tenant ON subscription_history
    USING (app_is_super_admin() OR institution_id = app_current_institution_id())
    WITH CHECK (app_is_super_admin() OR institution_id = app_current_institution_id());

ALTER TABLE audit_logs ENABLE ROW LEVEL SECURITY;
ALTER TABLE audit_logs FORCE ROW LEVEL SECURITY;

CREATE POLICY rls_audit_logs_tenant ON audit_logs
    USING (app_is_super_admin() OR institution_id = app_current_institution_id())
    WITH CHECK (app_is_super_admin() OR institution_id = app_current_institution_id() OR institution_id IS NULL);

-- ============================================================================
-- Seed Default Subscription Plans & Entitlements (UGX)
-- ============================================================================
INSERT INTO subscription_plans (plan_name, plan_code, description, price_amount, currency_code, billing_interval, is_active) VALUES
    ('Free Access Plan', 'FREE_TIER',   'Limited free access preserving historical academic records after subscription expiry', 0.00, 'UGX', 'FREE', TRUE),
    ('Standard School',  'STANDARD_UG', 'Core school management, attendance, marks, and standard report cards', 800000.00, 'UGX', 'YEARLY', TRUE),
    ('Premium Institution', 'PREMIUM_UG', 'Full suite: unlimited students, live online examinations, custom report templates, and analytics', 1500000.00, 'UGX', 'YEARLY', TRUE);

-- FREE_TIER entitlements (limited access, historical records always preserved)
INSERT INTO subscription_entitlements (plan_id, feature_code, limit_value, enabled)
SELECT p.id, e.feature_code, e.limit_value, e.enabled
FROM subscription_plans p
CROSS JOIN (VALUES
    ('MAX_STUDENTS', 100::BIGINT, TRUE),
    ('MAX_TEACHERS', 15::BIGINT, TRUE),
    ('LIVE_EXAMINATIONS', NULL::BIGINT, FALSE),
    ('ADVANCED_REPORTING', NULL::BIGINT, FALSE),
    ('CUSTOM_REPORT_TEMPLATES', NULL::BIGINT, FALSE),
    ('BULK_SMS_NOTIFICATIONS', NULL::BIGINT, FALSE)
) AS e(feature_code, limit_value, enabled)
WHERE p.plan_code = 'FREE_TIER';

-- STANDARD_UG entitlements
INSERT INTO subscription_entitlements (plan_id, feature_code, limit_value, enabled)
SELECT p.id, e.feature_code, e.limit_value, e.enabled
FROM subscription_plans p
CROSS JOIN (VALUES
    ('MAX_STUDENTS', 1500::BIGINT, TRUE),
    ('MAX_TEACHERS', 150::BIGINT, TRUE),
    ('LIVE_EXAMINATIONS', NULL::BIGINT, FALSE),
    ('ADVANCED_REPORTING', NULL::BIGINT, TRUE),
    ('CUSTOM_REPORT_TEMPLATES', NULL::BIGINT, TRUE),
    ('BULK_SMS_NOTIFICATIONS', NULL::BIGINT, TRUE)
) AS e(feature_code, limit_value, enabled)
WHERE p.plan_code = 'STANDARD_UG';

-- PREMIUM_UG entitlements
INSERT INTO subscription_entitlements (plan_id, feature_code, limit_value, enabled)
SELECT p.id, e.feature_code, e.limit_value, e.enabled
FROM subscription_plans p
CROSS JOIN (VALUES
    ('MAX_STUDENTS', 50000::BIGINT, TRUE),
    ('MAX_TEACHERS', 5000::BIGINT, TRUE),
    ('LIVE_EXAMINATIONS', NULL::BIGINT, TRUE),
    ('ADVANCED_REPORTING', NULL::BIGINT, TRUE),
    ('CUSTOM_REPORT_TEMPLATES', NULL::BIGINT, TRUE),
    ('BULK_SMS_NOTIFICATIONS', NULL::BIGINT, TRUE)
) AS e(feature_code, limit_value, enabled)
WHERE p.plan_code = 'PREMIUM_UG';

-- Seed default Platform Settings
INSERT INTO platform_settings (setting_key, setting_value) VALUES
    ('general', '{"platformName":"STAR PLATFORM","language":"English","defaultAcademicYear":"2026-2027","defaultTerm":"Term 1","timezone":"Africa/Kampala","dateFormat":"DD/MM/YYYY","itemsPerPage":25}'::jsonb),
    ('security', '{"passwordPolicy":"STRONG","sessionTimeoutMinutes":60,"twoFactorEnabled":true,"maxLoginAttempts":5,"accountLockMinutes":30}'::jsonb);
