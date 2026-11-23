-- ============================================================================
-- V9: Examination Management Tables (STAR-DBD-001 Section 13 + PostgreSQL RLS)
-- Supports both Physical and Online examinations with safe submission rules.
-- ============================================================================

CREATE TABLE examinations (
    id                 UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    institution_id     UUID NOT NULL REFERENCES institutions(id) ON DELETE CASCADE,
    academic_year_id   UUID NOT NULL REFERENCES academic_years(id) ON DELETE RESTRICT,
    academic_period_id UUID NOT NULL REFERENCES academic_periods(id) ON DELETE RESTRICT,
    subject_id         UUID NOT NULL REFERENCES subjects(id) ON DELETE RESTRICT,
    academic_unit_id   UUID REFERENCES academic_units(id) ON DELETE SET NULL,
    examination_name   VARCHAR(200) NOT NULL,
    examination_type   VARCHAR(50) NOT NULL DEFAULT 'TERM_EXAM',
    examination_mode   VARCHAR(30) NOT NULL DEFAULT 'PHYSICAL',
    total_marks        NUMERIC(8, 2) NOT NULL DEFAULT 100.00,
    pass_mark          NUMERIC(8, 2) NOT NULL DEFAULT 50.00,
    start_at           TIMESTAMPTZ,
    end_at             TIMESTAMPTZ,
    duration_minutes   INTEGER,
    venue              VARCHAR(150),
    instructions       TEXT,
    status             VARCHAR(30) NOT NULL DEFAULT 'DRAFT',
    created_by         UUID REFERENCES users(id) ON DELETE SET NULL,
    created_at         TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    CONSTRAINT chk_examinations_mode CHECK (examination_mode IN ('PHYSICAL', 'ONLINE')),
    CONSTRAINT chk_examinations_status CHECK (status IN ('DRAFT', 'SCHEDULED', 'ACTIVE', 'COMPLETED', 'PUBLISHED', 'CANCELLED')),
    CONSTRAINT chk_examinations_marks CHECK (total_marks > 0 AND pass_mark >= 0 AND pass_mark <= total_marks)
);

CREATE INDEX idx_examinations_inst_period ON examinations (institution_id, academic_period_id, status);

CREATE TABLE examination_questions (
    id             UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    institution_id UUID NOT NULL REFERENCES institutions(id) ON DELETE CASCADE,
    examination_id UUID NOT NULL REFERENCES examinations(id) ON DELETE CASCADE,
    question_type  VARCHAR(50) NOT NULL DEFAULT 'MCQ',
    question_text  TEXT NOT NULL,
    marks          NUMERIC(8, 2) NOT NULL DEFAULT 1.00,
    display_order  INTEGER NOT NULL DEFAULT 1,
    configuration  JSONB NOT NULL DEFAULT '{}'::jsonb,
    CONSTRAINT chk_exam_questions_type CHECK (question_type IN ('MCQ', 'WRITTEN', 'PRACTICAL', 'PROGRAMMING')),
    CONSTRAINT chk_exam_questions_marks CHECK (marks > 0)
);

CREATE INDEX idx_exam_questions_exam ON examination_questions (examination_id, display_order);

CREATE TABLE question_options (
    id            UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    question_id   UUID NOT NULL REFERENCES examination_questions(id) ON DELETE CASCADE,
    option_text   TEXT NOT NULL,
    is_correct    BOOLEAN NOT NULL DEFAULT FALSE,
    display_order INTEGER NOT NULL DEFAULT 1
);

CREATE INDEX idx_question_options_question ON question_options (question_id);

CREATE TABLE examination_submissions (
    id                   UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    institution_id       UUID NOT NULL REFERENCES institutions(id) ON DELETE CASCADE,
    examination_id       UUID NOT NULL REFERENCES examinations(id) ON DELETE CASCADE,
    student_id           UUID NOT NULL REFERENCES students(id) ON DELETE CASCADE,
    started_at           TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    submitted_at         TIMESTAMPTZ,
    submission_status    VARCHAR(30) NOT NULL DEFAULT 'IN_PROGRESS',
    submission_reference VARCHAR(100) NOT NULL,
    created_at           TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    CONSTRAINT uq_exam_submissions_student UNIQUE (examination_id, student_id),
    CONSTRAINT uq_exam_submissions_ref UNIQUE (submission_reference),
    CONSTRAINT chk_exam_submissions_status CHECK (submission_status IN ('IN_PROGRESS', 'SUBMITTED', 'TIMED_OUT'))
);

CREATE TABLE student_answers (
    id                 UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    submission_id      UUID NOT NULL REFERENCES examination_submissions(id) ON DELETE CASCADE,
    question_id        UUID NOT NULL REFERENCES examination_questions(id) ON DELETE CASCADE,
    answer_text        TEXT,
    selected_option_id UUID REFERENCES question_options(id) ON DELETE SET NULL,
    attachment_key     TEXT,
    saved_at           TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    CONSTRAINT uq_student_answers_sub_q UNIQUE (submission_id, question_id)
);

-- Row-Level Security
ALTER TABLE examinations ENABLE ROW LEVEL SECURITY;
ALTER TABLE examinations FORCE ROW LEVEL SECURITY;
CREATE POLICY rls_examinations_tenant ON examinations
    USING (app_is_super_admin() OR institution_id = app_current_institution_id())
    WITH CHECK (app_is_super_admin() OR institution_id = app_current_institution_id());

ALTER TABLE examination_questions ENABLE ROW LEVEL SECURITY;
ALTER TABLE examination_questions FORCE ROW LEVEL SECURITY;
CREATE POLICY rls_exam_questions_tenant ON examination_questions
    USING (app_is_super_admin() OR institution_id = app_current_institution_id())
    WITH CHECK (app_is_super_admin() OR institution_id = app_current_institution_id());

ALTER TABLE examination_submissions ENABLE ROW LEVEL SECURITY;
ALTER TABLE examination_submissions FORCE ROW LEVEL SECURITY;
CREATE POLICY rls_exam_submissions_tenant ON examination_submissions
    USING (app_is_super_admin() OR institution_id = app_current_institution_id())
    WITH CHECK (app_is_super_admin() OR institution_id = app_current_institution_id());
