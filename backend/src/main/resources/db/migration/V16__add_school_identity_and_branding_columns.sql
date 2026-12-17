-- ============================================================================
-- STAR PLATFORM — Phase 4 (Step 1): School Identity & Branding Columns
-- Extends `institutions` with school short name and customizable hex colors
-- (primary, secondary, and login accent) scoped strictly per school tenant.
-- ============================================================================

ALTER TABLE institutions
    ADD COLUMN IF NOT EXISTS short_name         VARCHAR(80),
    ADD COLUMN IF NOT EXISTS primary_color      VARCHAR(7) NOT NULL DEFAULT '#0d47a1',
    ADD COLUMN IF NOT EXISTS secondary_color    VARCHAR(7) NOT NULL DEFAULT '#d50000',
    ADD COLUMN IF NOT EXISTS login_accent_color VARCHAR(7) NOT NULL DEFAULT '#041d4d';

ALTER TABLE institutions
    DROP CONSTRAINT IF EXISTS chk_institutions_primary_color_hex,
    DROP CONSTRAINT IF EXISTS chk_institutions_secondary_color_hex,
    DROP CONSTRAINT IF EXISTS chk_institutions_login_accent_color_hex;

ALTER TABLE institutions
    ADD CONSTRAINT chk_institutions_primary_color_hex
        CHECK (primary_color ~ '^#[0-9A-Fa-f]{6}$'),
    ADD CONSTRAINT chk_institutions_secondary_color_hex
        CHECK (secondary_color ~ '^#[0-9A-Fa-f]{6}$'),
    ADD CONSTRAINT chk_institutions_login_accent_color_hex
        CHECK (login_accent_color ~ '^#[0-9A-Fa-f]{6}$');
