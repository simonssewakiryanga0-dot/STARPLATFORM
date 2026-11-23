-- ============================================================================
-- V4: PostgreSQL Row-Level Security (RLS) Helpers & Phase 2 Tenant Isolation
-- Enforces strict school-level data separation at the database engine layer
-- when queries run under the restricted `star_app` role (NOBYPASSRLS).
-- ============================================================================

-- Safe helper: returns verified institution UUID set via SET LOCAL for this transaction
CREATE OR REPLACE FUNCTION app_current_institution_id() RETURNS UUID AS $$
DECLARE
    val TEXT;
BEGIN
    val := current_setting('app.current_institution_id', true);
    IF val IS NULL OR val = '' THEN
        RETURN NULL;
    END IF;
    RETURN val::UUID;
EXCEPTION WHEN invalid_text_representation THEN
    RETURN NULL;
END;
$$ LANGUAGE plpgsql STABLE;

-- Safe helper: returns verified user UUID set via SET LOCAL for this transaction
CREATE OR REPLACE FUNCTION app_current_user_id() RETURNS UUID AS $$
DECLARE
    val TEXT;
BEGIN
    val := current_setting('app.current_user_id', true);
    IF val IS NULL OR val = '' THEN
        RETURN NULL;
    END IF;
    RETURN val::UUID;
EXCEPTION WHEN invalid_text_representation THEN
    RETURN NULL;
END;
$$ LANGUAGE plpgsql STABLE;

-- Safe helper: returns TRUE only when backend explicitly marks a verified SUPER_ADMIN transaction
CREATE OR REPLACE FUNCTION app_is_super_admin() RETURNS BOOLEAN AS $$
BEGIN
    RETURN COALESCE(current_setting('app.is_super_admin', true), 'false') = 'true';
END;
$$ LANGUAGE plpgsql STABLE;

-- ============================================================================
-- Enable Row-Level Security on Institution-Owned Tables
-- ============================================================================

-- 1. institution_photos
ALTER TABLE institution_photos ENABLE ROW LEVEL SECURITY;
ALTER TABLE institution_photos FORCE ROW LEVEL SECURITY;

CREATE POLICY rls_institution_photos_tenant ON institution_photos
    USING (app_is_super_admin() OR institution_id = app_current_institution_id())
    WITH CHECK (app_is_super_admin() OR institution_id = app_current_institution_id());

-- 2. institution_settings
ALTER TABLE institution_settings ENABLE ROW LEVEL SECURITY;
ALTER TABLE institution_settings FORCE ROW LEVEL SECURITY;

CREATE POLICY rls_institution_settings_tenant ON institution_settings
    USING (app_is_super_admin() OR institution_id = app_current_institution_id())
    WITH CHECK (app_is_super_admin() OR institution_id = app_current_institution_id());

-- 3. institution_memberships
-- Users may also view their own memberships during login/context resolution,
-- while cross-school membership listing/modification is strictly blocked.
ALTER TABLE institution_memberships ENABLE ROW LEVEL SECURITY;
ALTER TABLE institution_memberships FORCE ROW LEVEL SECURITY;

CREATE POLICY rls_institution_memberships_select ON institution_memberships
    FOR SELECT
    USING (
        app_is_super_admin()
        OR institution_id = app_current_institution_id()
        OR user_id = app_current_user_id()
    );

CREATE POLICY rls_institution_memberships_write ON institution_memberships
    FOR ALL
    USING (app_is_super_admin() OR institution_id = app_current_institution_id())
    WITH CHECK (app_is_super_admin() OR institution_id = app_current_institution_id());

-- 4. membership_roles (scoped through parent institution_membership)
ALTER TABLE membership_roles ENABLE ROW LEVEL SECURITY;
ALTER TABLE membership_roles FORCE ROW LEVEL SECURITY;

CREATE POLICY rls_membership_roles_tenant ON membership_roles
    USING (
        app_is_super_admin()
        OR EXISTS (
            SELECT 1 FROM institution_memberships m
            WHERE m.id = membership_roles.membership_id
              AND (m.institution_id = app_current_institution_id() OR m.user_id = app_current_user_id())
        )
    )
    WITH CHECK (
        app_is_super_admin()
        OR EXISTS (
            SELECT 1 FROM institution_memberships m
            WHERE m.id = membership_roles.membership_id
              AND m.institution_id = app_current_institution_id()
        )
    );

-- 5. user_permission_overrides (scoped through parent institution_membership)
ALTER TABLE user_permission_overrides ENABLE ROW LEVEL SECURITY;
ALTER TABLE user_permission_overrides FORCE ROW LEVEL SECURITY;

CREATE POLICY rls_user_permission_overrides_tenant ON user_permission_overrides
    USING (
        app_is_super_admin()
        OR EXISTS (
            SELECT 1 FROM institution_memberships m
            WHERE m.id = user_permission_overrides.membership_id
              AND (m.institution_id = app_current_institution_id() OR m.user_id = app_current_user_id())
        )
    )
    WITH CHECK (
        app_is_super_admin()
        OR EXISTS (
            SELECT 1 FROM institution_memberships m
            WHERE m.id = user_permission_overrides.membership_id
              AND m.institution_id = app_current_institution_id()
        )
    );
