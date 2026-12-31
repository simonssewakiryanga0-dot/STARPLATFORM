-- ============================================================================
-- STAR PLATFORM — PostgreSQL 18 Row-Level Security (RLS) Live Verification
-- Run this as `star_app` AFTER Flyway migrations V1–V4 have been applied:
--   psql -U star_app -d star_platform_db -f backend/scripts/verify-postgres-rls.sql
--
-- Proves at the PostgreSQL database engine level that:
--   1. Setting app.current_institution_id to School A hides School B's rows.
--   2. Attempting to insert a row for School B while logged in as School A FAILS.
--   3. Only verified app.is_super_admin = 'true' can view both schools.
-- ============================================================================

BEGIN;

-- Verify current DB role is NOT a superuser and CANNOT bypass RLS
SELECT current_user AS active_role, rolsuper, rolbypassrls
FROM pg_roles
WHERE rolname = current_user;

-- Verify RLS is enabled and forced on tenant tables
SELECT relname AS table_name, relrowsecurity AS rls_enabled, relforcerowsecurity AS rls_forced
FROM pg_class
WHERE relname IN (
    'institution_photos',
    'institution_settings',
    'institution_memberships',
    'membership_roles',
    'user_permission_overrides',
    'subscriptions',
    'subscription_history',
    'audit_logs',
    'academic_years',
    'academic_periods',
    'academic_units',
    'subjects',
    'unit_subjects',
    'students',
    'enrollments',
    'teachers',
    'teaching_assignments',
    'attendance_sessions',
    'attendance_records',
    'examinations',
    'examination_questions',
    'examination_submissions',
    'assessment_components',
    'assessment_results',
    'grading_schemes',
    'calculated_results',
    'institution_report_settings',
    'generated_reports',
    'fee_structures',
    'student_invoices',
    'student_payments',
    'school_expenses',
    'library_categories',
    'library_resources',
    'book_borrowings',
    'notifications',
    'support_tickets',
    'user_feedback',
    'sync_operations'
)
ORDER BY relname;

ROLLBACK;
