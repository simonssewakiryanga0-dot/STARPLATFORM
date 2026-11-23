-- ============================================================================
-- V7: Student & Teacher Management Tables (STAR-DBD-001 Sections 11 & 12)
-- Enforces per-school unique admission/staff numbers and PostgreSQL RLS.
-- ============================================================================

CREATE TABLE students (
    id                UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    institution_id    UUID NOT NULL REFERENCES institutions(id) ON DELETE CASCADE,
    user_id           UUID REFERENCES users(id) ON DELETE SET NULL,
    admission_number  VARCHAR(80) NOT NULL,
    first_name        VARCHAR(100) NOT NULL,
    middle_name       VARCHAR(100),
    last_name         VARCHAR(100) NOT NULL,
    date_of_birth     DATE,
    gender            VARCHAR(30),
    email             VARCHAR(255),
    phone_number      VARCHAR(30),
    address           TEXT,
    guardian_name     VARCHAR(150),
    guardian_phone    VARCHAR(30),
    guardian_email    VARCHAR(255),
    profile_image_key TEXT,
    admission_date    DATE NOT NULL DEFAULT CURRENT_DATE,
    status            VARCHAR(30) NOT NULL DEFAULT 'ACTIVE',
    notes             TEXT,
    created_at        TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    updated_at        TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    CONSTRAINT chk_students_status CHECK (status IN ('ACTIVE', 'ON_LEAVE', 'GRADUATED', 'TRANSFERRED', 'INACTIVE'))
);

-- DBR02: Admission number unique within its institution (two schools may reuse STU-2026-001)
CREATE UNIQUE INDEX uq_students_inst_admission ON students (institution_id, LOWER(admission_number));
CREATE INDEX idx_students_inst_status ON students (institution_id, status);
CREATE INDEX idx_students_user_id ON students (user_id);

CREATE TABLE enrollments (
    id                UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    institution_id    UUID NOT NULL REFERENCES institutions(id) ON DELETE CASCADE,
    student_id        UUID NOT NULL REFERENCES students(id) ON DELETE CASCADE,
    academic_year_id  UUID NOT NULL REFERENCES academic_years(id) ON DELETE RESTRICT,
    academic_unit_id  UUID NOT NULL REFERENCES academic_units(id) ON DELETE RESTRICT,
    roll_number       VARCHAR(40),
    enrollment_date   DATE NOT NULL DEFAULT CURRENT_DATE,
    enrollment_status VARCHAR(30) NOT NULL DEFAULT 'ACTIVE',
    created_at        TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    CONSTRAINT chk_enrollments_status CHECK (enrollment_status IN ('ACTIVE', 'COMPLETED', 'TRANSFERRED', 'WITHDRAWN'))
);

-- DBR04: Prevent duplicate active enrollment for the same student in the same academic year
CREATE UNIQUE INDEX uq_enrollments_active_student_year
    ON enrollments (institution_id, student_id, academic_year_id)
    WHERE enrollment_status = 'ACTIVE';
CREATE INDEX idx_enrollments_inst_unit ON enrollments (institution_id, academic_unit_id, academic_year_id);

CREATE TABLE teachers (
    id                 UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    institution_id     UUID NOT NULL REFERENCES institutions(id) ON DELETE CASCADE,
    user_id            UUID REFERENCES users(id) ON DELETE SET NULL,
    staff_number       VARCHAR(80) NOT NULL,
    first_name         VARCHAR(100) NOT NULL,
    last_name          VARCHAR(100) NOT NULL,
    gender             VARCHAR(30),
    date_of_birth      DATE,
    email              VARCHAR(255),
    phone_number       VARCHAR(30),
    department         VARCHAR(120),
    qualification      VARCHAR(150),
    experience_years   INTEGER DEFAULT 0,
    employment_type    VARCHAR(50) NOT NULL DEFAULT 'FULL_TIME',
    specialization     VARCHAR(150),
    employment_status  VARCHAR(30) NOT NULL DEFAULT 'ACTIVE',
    address            TEXT,
    home_town          VARCHAR(100),
    nationality        VARCHAR(80) DEFAULT 'Ugandan',
    next_of_kin_name   VARCHAR(150),
    next_of_kin_phone  VARCHAR(30),
    bio                TEXT,
    profile_image_key  TEXT,
    joined_at          DATE NOT NULL DEFAULT CURRENT_DATE,
    created_at         TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    updated_at         TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    CONSTRAINT chk_teachers_emp_type CHECK (employment_type IN ('FULL_TIME', 'PART_TIME', 'CONTRACT', 'NON_TEACHING')),
    CONSTRAINT chk_teachers_status CHECK (employment_status IN ('ACTIVE', 'ON_LEAVE', 'INACTIVE', 'RESIGNED')),
    CONSTRAINT chk_teachers_experience CHECK (experience_years IS NULL OR experience_years >= 0)
);

-- DBR03: Staff number unique within its institution
CREATE UNIQUE INDEX uq_teachers_inst_staff ON teachers (institution_id, LOWER(staff_number));
CREATE INDEX idx_teachers_inst_status ON teachers (institution_id, employment_status);
CREATE INDEX idx_teachers_user_id ON teachers (user_id);

CREATE TABLE teaching_assignments (
    id                 UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    institution_id     UUID NOT NULL REFERENCES institutions(id) ON DELETE CASCADE,
    teacher_id         UUID NOT NULL REFERENCES teachers(id) ON DELETE CASCADE,
    academic_unit_id   UUID NOT NULL REFERENCES academic_units(id) ON DELETE CASCADE,
    subject_id         UUID NOT NULL REFERENCES subjects(id) ON DELETE CASCADE,
    academic_year_id   UUID NOT NULL REFERENCES academic_years(id) ON DELETE CASCADE,
    academic_period_id UUID REFERENCES academic_periods(id) ON DELETE SET NULL,
    assigned_by        UUID REFERENCES users(id) ON DELETE SET NULL,
    status             VARCHAR(30) NOT NULL DEFAULT 'ACTIVE',
    created_at         TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    CONSTRAINT chk_teaching_assignments_status CHECK (status IN ('ACTIVE', 'COMPLETED'))
);

CREATE UNIQUE INDEX uq_teaching_assignments_active
    ON teaching_assignments (institution_id, teacher_id, academic_unit_id, subject_id, academic_year_id)
    WHERE status = 'ACTIVE';
CREATE INDEX idx_teaching_assignments_inst_teacher ON teaching_assignments (institution_id, teacher_id, status);

-- ============================================================================
-- Enable PostgreSQL Row-Level Security on All Student & Teacher Tables
-- ============================================================================
ALTER TABLE students ENABLE ROW LEVEL SECURITY;
ALTER TABLE students FORCE ROW LEVEL SECURITY;
CREATE POLICY rls_students_tenant ON students
    USING (app_is_super_admin() OR institution_id = app_current_institution_id())
    WITH CHECK (app_is_super_admin() OR institution_id = app_current_institution_id());

ALTER TABLE enrollments ENABLE ROW LEVEL SECURITY;
ALTER TABLE enrollments FORCE ROW LEVEL SECURITY;
CREATE POLICY rls_enrollments_tenant ON enrollments
    USING (app_is_super_admin() OR institution_id = app_current_institution_id())
    WITH CHECK (app_is_super_admin() OR institution_id = app_current_institution_id());

ALTER TABLE teachers ENABLE ROW LEVEL SECURITY;
ALTER TABLE teachers FORCE ROW LEVEL SECURITY;
CREATE POLICY rls_teachers_tenant ON teachers
    USING (app_is_super_admin() OR institution_id = app_current_institution_id())
    WITH CHECK (app_is_super_admin() OR institution_id = app_current_institution_id());

ALTER TABLE teaching_assignments ENABLE ROW LEVEL SECURITY;
ALTER TABLE teaching_assignments FORCE ROW LEVEL SECURITY;
CREATE POLICY rls_teaching_assignments_tenant ON teaching_assignments
    USING (app_is_super_admin() OR institution_id = app_current_institution_id())
    WITH CHECK (app_is_super_admin() OR institution_id = app_current_institution_id());
