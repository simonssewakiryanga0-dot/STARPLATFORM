-- ============================================================================
-- V2: Institution (School) Management & Membership Tables (STAR-DBD-001 Sec 7)
-- Supports Primary, Secondary, Vocational, Technical, College, and University.
-- ============================================================================

CREATE TABLE institutions (
    id                  UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    institution_code    VARCHAR(50) NOT NULL,
    institution_name    VARCHAR(255) NOT NULL,
    institution_type    VARCHAR(50) NOT NULL,
    registration_number VARCHAR(100),
    motto               VARCHAR(255),
    description         TEXT,
    email               VARCHAR(255) NOT NULL,
    phone_number        VARCHAR(30),
    website             VARCHAR(255),
    physical_address    TEXT,
    district            VARCHAR(100),
    country_code        CHAR(2) NOT NULL DEFAULT 'UG',
    logo_key            TEXT,
    timezone            VARCHAR(60) NOT NULL DEFAULT 'Africa/Kampala',
    status              VARCHAR(30) NOT NULL DEFAULT 'ACTIVE',
    created_at          TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    updated_at          TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    CONSTRAINT chk_institutions_type CHECK (
        institution_type IN ('PRIMARY', 'SECONDARY', 'VOCATIONAL', 'TECHNICAL', 'COLLEGE', 'UNIVERSITY')
    ),
    CONSTRAINT chk_institutions_status CHECK (
        status IN ('PENDING', 'ACTIVE', 'SUSPENDED', 'INACTIVE')
    )
);

CREATE UNIQUE INDEX uq_institutions_code_lower ON institutions (LOWER(institution_code));
CREATE INDEX idx_institutions_status ON institutions (status);
CREATE INDEX idx_institutions_type ON institutions (institution_type);

CREATE TABLE institution_photos (
    id             UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    institution_id UUID NOT NULL REFERENCES institutions(id) ON DELETE CASCADE,
    photo_key      TEXT NOT NULL,
    caption        VARCHAR(200),
    display_order  INTEGER NOT NULL DEFAULT 1,
    uploaded_by    UUID REFERENCES users(id) ON DELETE SET NULL,
    created_at     TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    CONSTRAINT chk_institution_photos_order CHECK (display_order BETWEEN 1 AND 10)
);

CREATE INDEX idx_institution_photos_institution_id ON institution_photos (institution_id);

CREATE TABLE institution_settings (
    id             UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    institution_id UUID NOT NULL REFERENCES institutions(id) ON DELETE CASCADE,
    setting_key    VARCHAR(100) NOT NULL,
    setting_value  JSONB NOT NULL DEFAULT '{}'::jsonb,
    updated_by     UUID REFERENCES users(id) ON DELETE SET NULL,
    updated_at     TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    CONSTRAINT uq_institution_settings_key UNIQUE (institution_id, setting_key)
);

CREATE INDEX idx_institution_settings_institution_id ON institution_settings (institution_id);

CREATE TABLE institution_memberships (
    id                UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    institution_id    UUID NOT NULL REFERENCES institutions(id) ON DELETE CASCADE,
    user_id           UUID NOT NULL REFERENCES users(id) ON DELETE CASCADE,
    membership_status VARCHAR(30) NOT NULL DEFAULT 'ACTIVE',
    joined_at         TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    created_at        TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    CONSTRAINT uq_institution_memberships_user UNIQUE (institution_id, user_id),
    CONSTRAINT chk_institution_memberships_status CHECK (
        membership_status IN ('PENDING', 'ACTIVE', 'SUSPENDED', 'INACTIVE')
    )
);

CREATE INDEX idx_institution_memberships_user_inst ON institution_memberships (user_id, institution_id);
CREATE INDEX idx_institution_memberships_inst ON institution_memberships (institution_id);
