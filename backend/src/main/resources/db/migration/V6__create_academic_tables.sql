-- ============================================================================
-- V6: Academic Structure Tables (STAR-DBD-001 Section 10 + School Admin Mockups)
-- Supports Secondary, Primary, Vocational, Technical, College & University.
-- ============================================================================

CREATE TABLE academic_years (
    id             UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    institution_id UUID NOT NULL REFERENCES institutions(id) ON DELETE CASCADE,
    year_name      VARCHAR(50) NOT NULL,
    start_date     DATE NOT NULL,
    end_date       DATE NOT NULL,
    status         VARCHAR(30) NOT NULL DEFAULT 'PLANNED',
    created_at     TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    CONSTRAINT chk_academic_years_dates CHECK (end_date > start_date),
    CONSTRAINT chk_academic_years_status CHECK (status IN ('PLANNED', 'ACTIVE', 'COMPLETED'))
);

CREATE UNIQUE INDEX uq_academic_years_inst_name ON academic_years (institution_id, LOWER(year_name));
CREATE INDEX idx_academic_years_inst ON academic_years (institution_id);

CREATE TABLE academic_periods (
    id               UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    institution_id   UUID NOT NULL REFERENCES institutions(id) ON DELETE CASCADE,
    academic_year_id UUID NOT NULL REFERENCES academic_years(id) ON DELETE CASCADE,
    period_name      VARCHAR(100) NOT NULL,
    period_type      VARCHAR(40) NOT NULL DEFAULT 'TERM',
    start_date       DATE NOT NULL,
    end_date         DATE NOT NULL,
    status           VARCHAR(30) NOT NULL DEFAULT 'PLANNED',
    created_at       TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    CONSTRAINT chk_academic_periods_dates CHECK (end_date > start_date),
    CONSTRAINT chk_academic_periods_type CHECK (period_type IN ('TERM', 'SEMESTER', 'TRIMESTER', 'QUARTER')),
    CONSTRAINT chk_academic_periods_status CHECK (status IN ('PLANNED', 'ACTIVE', 'COMPLETED'))
);

CREATE UNIQUE INDEX uq_academic_periods_year_name ON academic_periods (institution_id, academic_year_id, LOWER(period_name));
CREATE INDEX idx_academic_periods_inst ON academic_periods (institution_id, academic_year_id);

CREATE TABLE academic_units (
    id                    UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    institution_id        UUID NOT NULL REFERENCES institutions(id) ON DELETE CASCADE,
    parent_unit_id        UUID REFERENCES academic_units(id) ON DELETE RESTRICT,
    unit_code             VARCHAR(60) NOT NULL,
    unit_name             VARCHAR(200) NOT NULL,
    unit_type             VARCHAR(50) NOT NULL,
    academic_level        VARCHAR(100),
    stream_name           VARCHAR(60),
    capacity              INTEGER,
    class_teacher_user_id UUID REFERENCES users(id) ON DELETE SET NULL,
    description           TEXT,
    status                VARCHAR(30) NOT NULL DEFAULT 'ACTIVE',
    created_at            TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    CONSTRAINT chk_academic_units_type CHECK (
        unit_type IN ('FACULTY', 'DEPARTMENT', 'PROGRAMME', 'CLASS', 'STREAM', 'COHORT', 'TRADE_GROUP')
    ),
    CONSTRAINT chk_academic_units_capacity CHECK (capacity IS NULL OR capacity > 0),
    CONSTRAINT chk_academic_units_status CHECK (status IN ('ACTIVE', 'INACTIVE'))
);

CREATE UNIQUE INDEX uq_academic_units_inst_code ON academic_units (institution_id, LOWER(unit_code));
CREATE INDEX idx_academic_units_inst_parent ON academic_units (institution_id, parent_unit_id);

CREATE TABLE subjects (
    id                   UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    institution_id       UUID NOT NULL REFERENCES institutions(id) ON DELETE CASCADE,
    subject_code         VARCHAR(60) NOT NULL,
    subject_name         VARCHAR(200) NOT NULL,
    subject_type         VARCHAR(40) NOT NULL DEFAULT 'SUBJECT',
    category             VARCHAR(30) NOT NULL DEFAULT 'CORE',
    credit_units         NUMERIC(6, 2),
    weekly_periods       INTEGER,
    maximum_marks        NUMERIC(8, 2) NOT NULL DEFAULT 100.00,
    pass_mark            NUMERIC(8, 2) NOT NULL DEFAULT 50.00,
    ca_weight_percentage NUMERIC(5, 2) NOT NULL DEFAULT 40.00,
    exam_weight_percentage NUMERIC(5, 2) NOT NULL DEFAULT 60.00,
    description          TEXT,
    status               VARCHAR(30) NOT NULL DEFAULT 'ACTIVE',
    created_at           TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    CONSTRAINT chk_subjects_type CHECK (subject_type IN ('SUBJECT', 'COURSE', 'MODULE')),
    CONSTRAINT chk_subjects_category CHECK (category IN ('CORE', 'ELECTIVE', 'OPTIONAL')),
    CONSTRAINT chk_subjects_marks CHECK (maximum_marks > 0 AND pass_mark >= 0 AND pass_mark <= maximum_marks),
    CONSTRAINT chk_subjects_weights CHECK (ca_weight_percentage >= 0 AND exam_weight_percentage >= 0 AND (ca_weight_percentage + exam_weight_percentage) = 100.00),
    CONSTRAINT chk_subjects_status CHECK (status IN ('ACTIVE', 'INACTIVE'))
);

CREATE UNIQUE INDEX uq_subjects_inst_code ON subjects (institution_id, LOWER(subject_code));
CREATE INDEX idx_subjects_inst ON subjects (institution_id);

CREATE TABLE unit_subjects (
    id               UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    institution_id   UUID NOT NULL REFERENCES institutions(id) ON DELETE CASCADE,
    academic_unit_id UUID NOT NULL REFERENCES academic_units(id) ON DELETE CASCADE,
    subject_id       UUID NOT NULL REFERENCES subjects(id) ON DELETE CASCADE,
    academic_year_id UUID NOT NULL REFERENCES academic_years(id) ON DELETE CASCADE,
    required         BOOLEAN NOT NULL DEFAULT TRUE,
    CONSTRAINT uq_unit_subjects UNIQUE (institution_id, academic_unit_id, subject_id, academic_year_id)
);

CREATE INDEX idx_unit_subjects_inst_unit ON unit_subjects (institution_id, academic_unit_id);

-- ============================================================================
-- Enable PostgreSQL Row-Level Security on All Academic Tables
-- ============================================================================
ALTER TABLE academic_years ENABLE ROW LEVEL SECURITY;
ALTER TABLE academic_years FORCE ROW LEVEL SECURITY;
CREATE POLICY rls_academic_years_tenant ON academic_years
    USING (app_is_super_admin() OR institution_id = app_current_institution_id())
    WITH CHECK (app_is_super_admin() OR institution_id = app_current_institution_id());

ALTER TABLE academic_periods ENABLE ROW LEVEL SECURITY;
ALTER TABLE academic_periods FORCE ROW LEVEL SECURITY;
CREATE POLICY rls_academic_periods_tenant ON academic_periods
    USING (app_is_super_admin() OR institution_id = app_current_institution_id())
    WITH CHECK (app_is_super_admin() OR institution_id = app_current_institution_id());

ALTER TABLE academic_units ENABLE ROW LEVEL SECURITY;
ALTER TABLE academic_units FORCE ROW LEVEL SECURITY;
CREATE POLICY rls_academic_units_tenant ON academic_units
    USING (app_is_super_admin() OR institution_id = app_current_institution_id())
    WITH CHECK (app_is_super_admin() OR institution_id = app_current_institution_id());

ALTER TABLE subjects ENABLE ROW LEVEL SECURITY;
ALTER TABLE subjects FORCE ROW LEVEL SECURITY;
CREATE POLICY rls_subjects_tenant ON subjects
    USING (app_is_super_admin() OR institution_id = app_current_institution_id())
    WITH CHECK (app_is_super_admin() OR institution_id = app_current_institution_id());

ALTER TABLE unit_subjects ENABLE ROW LEVEL SECURITY;
ALTER TABLE unit_subjects FORCE ROW LEVEL SECURITY;
CREATE POLICY rls_unit_subjects_tenant ON unit_subjects
    USING (app_is_super_admin() OR institution_id = app_current_institution_id())
    WITH CHECK (app_is_super_admin() OR institution_id = app_current_institution_id());
