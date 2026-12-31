-- ============================================================================
-- V22: Extend user_feedback with automatic screen/route context capture
-- Row-level RLS policy `rls_user_feedback_access` (V21) remains enforced on
-- the whole table and automatically covers `page_url_or_screen`.
-- ============================================================================

ALTER TABLE user_feedback
    ADD COLUMN IF NOT EXISTS page_url_or_screen VARCHAR(255);
