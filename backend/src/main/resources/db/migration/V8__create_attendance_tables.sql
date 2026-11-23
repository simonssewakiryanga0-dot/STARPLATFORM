-- ============================================================================
-- V8: Attendance Management Tables (STAR-DBD-001 Section 16 + PostgreSQL RLS)
-- Enforces DBR08: one attendance record per student per attendance session.
-- ============================================================================

CREATE TABLE attendance_sessions (
    id                 UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    institution_id     UUID NOT NULL REFERENCES institutions(id) ON DELETE CASCADE,
    academic_unit_id   UUID NOT NULL REFERENCES academic_units(id) ON DELETE CASCADE,
    academic_period_id UUID REFERENCES academic_periods(id) ON DELETE SET NULL,
    subject_id         UUID REFERENCES subjects(id) ON DELETE SET NULL,
    teacher_id         UUID REFERENCES teachers(id) ON DELETE SET NULL,
    session_date       DATE NOT NULL,
    session_type       VARCHAR(40) NOT NULL DEFAULT 'CLASS',
    status             VARCHAR(30) NOT NULL DEFAULT 'OPEN',
    created_by         UUID REFERENCES users(id) ON DELETE SET NULL,
    created_at         TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    CONSTRAINT chk_attendance_sessions_type CHECK (session_type IN ('CLASS', 'SUBJECT', 'PRACTICAL', 'MORNING', 'AFTERNOON')),
    CONSTRAINT chk_attendance_sessions_status CHECK (status IN ('OPEN', 'COMPLETED'))
);

CREATE INDEX idx_attendance_sessions_inst_date ON attendance_sessions (institution_id, session_date DESC);
CREATE INDEX idx_attendance_sessions_unit ON attendance_sessions (institution_id, academic_unit_id, session_date);

CREATE TABLE attendance_records (
    id                    UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    institution_id        UUID NOT NULL REFERENCES institutions(id) ON DELETE CASCADE,
    attendance_session_id UUID NOT NULL REFERENCES attendance_sessions(id) ON DELETE CASCADE,
    student_id            UUID NOT NULL REFERENCES students(id) ON DELETE CASCADE,
    attendance_status     VARCHAR(30) NOT NULL,
    remarks               TEXT,
    recorded_by           UUID REFERENCES users(id) ON DELETE SET NULL,
    recorded_at           TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    CONSTRAINT uq_attendance_records_session_student UNIQUE (attendance_session_id, student_id),
    CONSTRAINT chk_attendance_records_status CHECK (attendance_status IN ('PRESENT', 'ABSENT', 'LATE', 'EXCUSED'))
);

CREATE INDEX idx_attendance_records_session ON attendance_records (attendance_session_id, student_id);
CREATE INDEX idx_attendance_records_student ON attendance_records (institution_id, student_id);

-- Row-Level Security
ALTER TABLE attendance_sessions ENABLE ROW LEVEL SECURITY;
ALTER TABLE attendance_sessions FORCE ROW LEVEL SECURITY;
CREATE POLICY rls_attendance_sessions_tenant ON attendance_sessions
    USING (app_is_super_admin() OR institution_id = app_current_institution_id())
    WITH CHECK (app_is_super_admin() OR institution_id = app_current_institution_id());

ALTER TABLE attendance_records ENABLE ROW LEVEL SECURITY;
ALTER TABLE attendance_records FORCE ROW LEVEL SECURITY;
CREATE POLICY rls_attendance_records_tenant ON attendance_records
    USING (app_is_super_admin() OR institution_id = app_current_institution_id())
    WITH CHECK (app_is_super_admin() OR institution_id = app_current_institution_id());
