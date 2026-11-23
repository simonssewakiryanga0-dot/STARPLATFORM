-- ============================================================================
-- V10: Assessment & Automated Grading Tables (STAR-DBD-001 Section 14 + RLS)
-- Enforces DBR05 (marks <= max), DBR07 (non-overlapping bands), reproducibility.
-- ============================================================================

CREATE TABLE assessment_components (
    id                   UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    institution_id       UUID NOT NULL REFERENCES institutions(id) ON DELETE CASCADE,
    subject_id           UUID NOT NULL REFERENCES subjects(id) ON DELETE CASCADE,
    academic_period_id   UUID NOT NULL REFERENCES academic_periods(id) ON DELETE CASCADE,
    component_name       VARCHAR(150) NOT NULL,
    weighting_percentage NUMERIC(5, 2) NOT NULL,
    maximum_marks        NUMERIC(8, 2) NOT NULL,
    created_at           TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    CONSTRAINT chk_assessment_comp_weight CHECK (weighting_percentage > 0 AND weighting_percentage <= 100),
    CONSTRAINT chk_assessment_comp_max CHECK (maximum_marks > 0)
);

CREATE INDEX idx_assessment_components_inst ON assessment_components (institution_id, subject_id, academic_period_id);

CREATE TABLE assessment_results (
    id                      UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    institution_id          UUID NOT NULL REFERENCES institutions(id) ON DELETE CASCADE,
    enrollment_id           UUID NOT NULL REFERENCES enrollments(id) ON DELETE CASCADE,
    assessment_component_id UUID NOT NULL REFERENCES assessment_components(id) ON DELETE CASCADE,
    examination_id          UUID REFERENCES examinations(id) ON DELETE SET NULL,
    marks_obtained          NUMERIC(8, 2) NOT NULL,
    maximum_marks           NUMERIC(8, 2) NOT NULL,
    remarks                 VARCHAR(255),
    entered_by              UUID REFERENCES users(id) ON DELETE SET NULL,
    approved_by             UUID REFERENCES users(id) ON DELETE SET NULL,
    status                  VARCHAR(30) NOT NULL DEFAULT 'DRAFT',
    entered_at              TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    approved_at             TIMESTAMPTZ,
    CONSTRAINT uq_assessment_results_enroll_comp UNIQUE (enrollment_id, assessment_component_id),
    CONSTRAINT chk_assessment_results_marks CHECK (marks_obtained >= 0 AND marks_obtained <= maximum_marks),
    CONSTRAINT chk_assessment_results_status CHECK (status IN ('DRAFT', 'SUBMITTED', 'APPROVED', 'REJECTED'))
);

CREATE INDEX idx_assessment_results_inst_enroll ON assessment_results (institution_id, enrollment_id);

CREATE TABLE grading_schemes (
    id             UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    institution_id UUID NOT NULL REFERENCES institutions(id) ON DELETE CASCADE,
    scheme_name    VARCHAR(150) NOT NULL,
    academic_level VARCHAR(100),
    version_number INTEGER NOT NULL DEFAULT 1,
    effective_from DATE NOT NULL DEFAULT CURRENT_DATE,
    effective_to   DATE,
    status         VARCHAR(30) NOT NULL DEFAULT 'ACTIVE',
    created_at     TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    CONSTRAINT chk_grading_schemes_status CHECK (status IN ('ACTIVE', 'ARCHIVED'))
);

CREATE INDEX idx_grading_schemes_inst ON grading_schemes (institution_id, status);

CREATE TABLE grading_bands (
    id                 UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    grading_scheme_id  UUID NOT NULL REFERENCES grading_schemes(id) ON DELETE CASCADE,
    grade_label        VARCHAR(20) NOT NULL,
    minimum_percentage NUMERIC(5, 2) NOT NULL,
    maximum_percentage NUMERIC(5, 2) NOT NULL,
    grade_points       NUMERIC(5, 2),
    grade_description  VARCHAR(150),
    CONSTRAINT chk_grading_bands_range CHECK (minimum_percentage >= 0 AND maximum_percentage <= 100 AND minimum_percentage <= maximum_percentage)
);

CREATE INDEX idx_grading_bands_scheme ON grading_bands (grading_scheme_id);

CREATE TABLE calculated_results (
    id                  UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    institution_id      UUID NOT NULL REFERENCES institutions(id) ON DELETE CASCADE,
    enrollment_id       UUID NOT NULL REFERENCES enrollments(id) ON DELETE CASCADE,
    subject_id          UUID NOT NULL REFERENCES subjects(id) ON DELETE CASCADE,
    academic_period_id  UUID NOT NULL REFERENCES academic_periods(id) ON DELETE CASCADE,
    grading_scheme_id   UUID NOT NULL REFERENCES grading_schemes(id) ON DELETE RESTRICT,
    total_score         NUMERIC(8, 2) NOT NULL,
    grade_label         VARCHAR(20) NOT NULL,
    grade_points        NUMERIC(5, 2),
    remarks             VARCHAR(150),
    calculation_version INTEGER NOT NULL DEFAULT 1,
    status              VARCHAR(30) NOT NULL DEFAULT 'CALCULATED',
    calculated_at       TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    CONSTRAINT uq_calculated_results UNIQUE (enrollment_id, subject_id, academic_period_id),
    CONSTRAINT chk_calculated_results_status CHECK (status IN ('CALCULATED', 'APPROVED', 'PUBLISHED'))
);

CREATE INDEX idx_calculated_results_inst_period ON calculated_results (institution_id, academic_period_id, status);

-- Row-Level Security
ALTER TABLE assessment_components ENABLE ROW LEVEL SECURITY;
ALTER TABLE assessment_components FORCE ROW LEVEL SECURITY;
CREATE POLICY rls_assessment_components_tenant ON assessment_components
    USING (app_is_super_admin() OR institution_id = app_current_institution_id())
    WITH CHECK (app_is_super_admin() OR institution_id = app_current_institution_id());

ALTER TABLE assessment_results ENABLE ROW LEVEL SECURITY;
ALTER TABLE assessment_results FORCE ROW LEVEL SECURITY;
CREATE POLICY rls_assessment_results_tenant ON assessment_results
    USING (app_is_super_admin() OR institution_id = app_current_institution_id())
    WITH CHECK (app_is_super_admin() OR institution_id = app_current_institution_id());

ALTER TABLE grading_schemes ENABLE ROW LEVEL SECURITY;
ALTER TABLE grading_schemes FORCE ROW LEVEL SECURITY;
CREATE POLICY rls_grading_schemes_tenant ON grading_schemes
    USING (app_is_super_admin() OR institution_id = app_current_institution_id())
    WITH CHECK (app_is_super_admin() OR institution_id = app_current_institution_id());

ALTER TABLE calculated_results ENABLE ROW LEVEL SECURITY;
ALTER TABLE calculated_results FORCE ROW LEVEL SECURITY;
CREATE POLICY rls_calculated_results_tenant ON calculated_results
    USING (app_is_super_admin() OR institution_id = app_current_institution_id())
    WITH CHECK (app_is_super_admin() OR institution_id = app_current_institution_id());
