-- ============================================================================
-- V11: Report Card Templates & Generated Report Cards (STAR-DBD-001 Section 15)
-- Seeds 3 Super Admin platform templates matching approved UI mockups.
-- ============================================================================

CREATE TABLE report_templates (
    id                UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    institution_id    UUID REFERENCES institutions(id) ON DELETE CASCADE,
    template_code     VARCHAR(60) NOT NULL,
    template_name     VARCHAR(200) NOT NULL,
    template_category VARCHAR(60) NOT NULL DEFAULT 'GENERAL',
    description       TEXT,
    owner_type        VARCHAR(30) NOT NULL DEFAULT 'PLATFORM',
    status            VARCHAR(30) NOT NULL DEFAULT 'PUBLISHED',
    created_by        UUID REFERENCES users(id) ON DELETE SET NULL,
    created_at        TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    CONSTRAINT uq_report_templates_code UNIQUE (template_code),
    CONSTRAINT chk_report_templates_owner CHECK (owner_type IN ('PLATFORM', 'INSTITUTION')),
    CONSTRAINT chk_report_templates_status CHECK (status IN ('DRAFT', 'PUBLISHED', 'ARCHIVED'))
);

CREATE TABLE report_template_versions (
    id                     UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    template_id            UUID NOT NULL REFERENCES report_templates(id) ON DELETE CASCADE,
    version_number         INTEGER NOT NULL DEFAULT 1,
    layout_configuration   JSONB NOT NULL DEFAULT '{}'::jsonb,
    style_configuration    JSONB NOT NULL DEFAULT '{}'::jsonb,
    allowed_customizations JSONB NOT NULL DEFAULT '{}'::jsonb,
    published_at           TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    CONSTRAINT uq_report_template_version UNIQUE (template_id, version_number)
);

CREATE TABLE institution_report_settings (
    id                  UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    institution_id      UUID NOT NULL REFERENCES institutions(id) ON DELETE CASCADE,
    template_version_id UUID NOT NULL REFERENCES report_template_versions(id) ON DELETE RESTRICT,
    customization       JSONB NOT NULL DEFAULT '{}'::jsonb,
    updated_by          UUID REFERENCES users(id) ON DELETE SET NULL,
    updated_at          TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    CONSTRAINT uq_inst_report_settings UNIQUE (institution_id)
);

CREATE TABLE generated_reports (
    id                  UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    institution_id      UUID NOT NULL REFERENCES institutions(id) ON DELETE CASCADE,
    student_id          UUID NOT NULL REFERENCES students(id) ON DELETE CASCADE,
    enrollment_id       UUID NOT NULL REFERENCES enrollments(id) ON DELETE CASCADE,
    template_version_id UUID NOT NULL REFERENCES report_template_versions(id) ON DELETE RESTRICT,
    academic_period_id  UUID NOT NULL REFERENCES academic_periods(id) ON DELETE RESTRICT,
    average_score       NUMERIC(6, 2),
    overall_grade       VARCHAR(20),
    class_rank          INTEGER,
    class_size          INTEGER,
    file_key            TEXT NOT NULL,
    report_status       VARCHAR(30) NOT NULL DEFAULT 'GENERATED',
    generated_by        UUID REFERENCES users(id) ON DELETE SET NULL,
    generated_at        TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    CONSTRAINT chk_generated_reports_status CHECK (report_status IN ('GENERATED', 'APPROVED', 'PUBLISHED'))
);

CREATE INDEX idx_generated_reports_inst_period ON generated_reports (institution_id, academic_period_id);
CREATE INDEX idx_generated_reports_student ON generated_reports (institution_id, student_id);

-- Row-Level Security
ALTER TABLE institution_report_settings ENABLE ROW LEVEL SECURITY;
ALTER TABLE institution_report_settings FORCE ROW LEVEL SECURITY;
CREATE POLICY rls_inst_report_settings_tenant ON institution_report_settings
    USING (app_is_super_admin() OR institution_id = app_current_institution_id())
    WITH CHECK (app_is_super_admin() OR institution_id = app_current_institution_id());

ALTER TABLE generated_reports ENABLE ROW LEVEL SECURITY;
ALTER TABLE generated_reports FORCE ROW LEVEL SECURITY;
CREATE POLICY rls_generated_reports_tenant ON generated_reports
    USING (app_is_super_admin() OR institution_id = app_current_institution_id())
    WITH CHECK (app_is_super_admin() OR institution_id = app_current_institution_id());

-- Seed 3 official Super Admin Report Card Templates (matching approved mockup)
INSERT INTO report_templates (template_code, template_name, template_category, description, owner_type, status) VALUES
    ('CLASSIC_ACADEMIC', 'Classic (Academic)', 'SECONDARY', 'Traditional academic report card with school crest, detailed component breakdown, and teacher remarks', 'PLATFORM', 'PUBLISHED'),
    ('MODERN_BLUE',      'Modern (With Logo)', 'GENERAL',   'STAR PLATFORM Royal Blue modern report card displaying STAR PLATFORM logo and school crest', 'PLATFORM', 'PUBLISHED'),
    ('SIMPLE_PRIMARY',   'Simple (Primary)',   'PRIMARY',   'Clean, easy-to-read primary school report card layout', 'PLATFORM', 'PUBLISHED');

INSERT INTO report_template_versions (template_id, version_number, layout_configuration, style_configuration, allowed_customizations)
SELECT id, 1,
       '{"showRanking":true,"showAverage":true,"showComments":true}'::jsonb,
       '{"primaryColor":"#0D47A1","accentColor":"#D50000"}'::jsonb,
       '{"allowSchoolLogo":true,"allowMotto":true,"allowHeadteacherSignature":true}'::jsonb
FROM report_templates;
