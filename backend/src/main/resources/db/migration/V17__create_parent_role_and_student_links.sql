-- ============================================================================
-- STAR PLATFORM — Phase 4 (Step 4): PARENT Role & Tenant-Isolated Parent-Student Links
-- Enables Parent Portal access scoped strictly to the parent's linked children
-- within their school, enforced by PostgreSQL Forced Row-Level Security (RLS).
-- ============================================================================

INSERT INTO roles (role_name, role_scope, description, is_system_role)
VALUES ('PARENT', 'INSTITUTION', 'Parent or guardian viewing linked children, fee balances, and receipts', TRUE)
ON CONFLICT (role_name) DO NOTHING;

INSERT INTO permissions (permission_code, permission_name, module_name, description) VALUES
    ('parent.portal.read',    'View Parent Portal',      'portal',  'View linked children, school branding, invoices, and receipts'),
    ('parent.payment.create', 'Submit Student Payment',  'finance', 'Submit full or partial UGX fee payment for a linked child')
ON CONFLICT (permission_code) DO NOTHING;

INSERT INTO role_permissions (role_id, permission_id)
SELECT r.id, p.id
FROM roles r
JOIN permissions p ON p.permission_code IN (
    'parent.portal.read',
    'parent.payment.create'
)
WHERE r.role_name = 'PARENT'
ON CONFLICT DO NOTHING;

CREATE TABLE IF NOT EXISTS parent_student_links (
    id              UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    institution_id  UUID NOT NULL REFERENCES institutions(id) ON DELETE CASCADE,
    parent_user_id  UUID NOT NULL REFERENCES users(id) ON DELETE CASCADE,
    student_id      UUID NOT NULL REFERENCES students(id) ON DELETE CASCADE,
    relationship    VARCHAR(50) NOT NULL DEFAULT 'GUARDIAN',
    is_primary      BOOLEAN NOT NULL DEFAULT TRUE,
    status          VARCHAR(30) NOT NULL DEFAULT 'ACTIVE',
    created_by      UUID REFERENCES users(id) ON DELETE SET NULL,
    created_at      TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    CONSTRAINT uq_parent_student_link UNIQUE (institution_id, parent_user_id, student_id),
    CONSTRAINT chk_parent_student_link_status CHECK (status IN ('ACTIVE', 'INACTIVE'))
);

CREATE INDEX IF NOT EXISTS idx_parent_links_inst_parent
    ON parent_student_links (institution_id, parent_user_id);

CREATE INDEX IF NOT EXISTS idx_parent_links_inst_student
    ON parent_student_links (institution_id, student_id);

ALTER TABLE parent_student_links ENABLE ROW LEVEL SECURITY;
ALTER TABLE parent_student_links FORCE ROW LEVEL SECURITY;

DROP POLICY IF EXISTS rls_parent_student_links_tenant ON parent_student_links;
CREATE POLICY rls_parent_student_links_tenant ON parent_student_links
    USING (app_is_super_admin() OR institution_id = app_current_institution_id())
    WITH CHECK (app_is_super_admin() OR institution_id = app_current_institution_id());
