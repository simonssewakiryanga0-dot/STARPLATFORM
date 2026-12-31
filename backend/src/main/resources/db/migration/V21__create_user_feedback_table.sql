-- ============================================================================
-- V21: User-to-Super-Admin Feedback System (PostgreSQL Forced RLS)
-- Allows every authenticated user (School Admin, Teacher, Student, Parent,
-- Accountant) to send private product feedback, bug reports, feature requests,
-- complaints, and star ratings directly to the STAR PLATFORM Super Admin.
--
-- Security: Forced RLS ensures ONLY the submitting user and verified
-- SUPER_ADMIN sessions can read or write a feedback row. School Admins CANNOT
-- see feedback submitted by other users in their school.
-- ============================================================================

CREATE TABLE IF NOT EXISTS user_feedback (
    id                UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    reference_number  VARCHAR(40) NOT NULL,
    user_id           UUID NOT NULL REFERENCES users(id) ON DELETE CASCADE,
    institution_id    UUID REFERENCES institutions(id) ON DELETE SET NULL,
    sender_name       VARCHAR(200) NOT NULL,
    sender_email      VARCHAR(255),
    sender_role       VARCHAR(40) NOT NULL,
    institution_name  VARCHAR(255),
    category          VARCHAR(40) NOT NULL,
    rating            SMALLINT,
    subject           VARCHAR(200) NOT NULL,
    message           TEXT NOT NULL,
    source_client     VARCHAR(20) NOT NULL DEFAULT 'WEB',
    status            VARCHAR(20) NOT NULL DEFAULT 'NEW',
    super_admin_reply TEXT,
    responded_by      UUID REFERENCES users(id) ON DELETE SET NULL,
    responded_at      TIMESTAMPTZ,
    created_at        TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    updated_at        TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    CONSTRAINT uq_user_feedback_ref UNIQUE (reference_number),
    CONSTRAINT chk_user_feedback_category CHECK (
        category IN ('SUGGESTION', 'BUG', 'FEATURE_REQUEST', 'COMPLAINT', 'PRAISE', 'OTHER')
    ),
    CONSTRAINT chk_user_feedback_rating CHECK (
        rating IS NULL OR (rating >= 1 AND rating <= 5)
    ),
    CONSTRAINT chk_user_feedback_source CHECK (
        source_client IN ('WEB', 'DESKTOP', 'MOBILE', 'API')
    ),
    CONSTRAINT chk_user_feedback_status CHECK (
        status IN ('NEW', 'REVIEWED', 'PLANNED', 'RESOLVED', 'DISMISSED')
    )
);

CREATE INDEX IF NOT EXISTS idx_user_feedback_status_created
    ON user_feedback (status, created_at DESC);

CREATE INDEX IF NOT EXISTS idx_user_feedback_user_created
    ON user_feedback (user_id, created_at DESC);

CREATE INDEX IF NOT EXISTS idx_user_feedback_inst_created
    ON user_feedback (institution_id, created_at DESC);

ALTER TABLE user_feedback ENABLE ROW LEVEL SECURITY;
ALTER TABLE user_feedback FORCE ROW LEVEL SECURITY;

DROP POLICY IF EXISTS rls_user_feedback_access ON user_feedback;
CREATE POLICY rls_user_feedback_access ON user_feedback
    USING (
        app_is_super_admin()
        OR user_id = app_current_user_id()
    )
    WITH CHECK (
        app_is_super_admin()
        OR user_id = app_current_user_id()
    );
