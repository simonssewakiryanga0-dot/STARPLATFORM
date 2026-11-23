-- ============================================================================
-- V3: Role-Based Access Control (RBAC) Tables & Core Seed Data
-- (STAR-DBD-001 Section 8 + Platform-Scoped Role Separation)
-- ============================================================================

CREATE TABLE roles (
    id             UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    role_name      VARCHAR(100) NOT NULL,
    role_scope     VARCHAR(30) NOT NULL,
    description    TEXT,
    is_system_role BOOLEAN NOT NULL DEFAULT TRUE,
    created_at     TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    CONSTRAINT uq_roles_name UNIQUE (role_name),
    CONSTRAINT chk_roles_scope CHECK (role_scope IN ('PLATFORM', 'INSTITUTION'))
);

CREATE TABLE permissions (
    id              UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    permission_code VARCHAR(120) NOT NULL,
    permission_name VARCHAR(150) NOT NULL,
    module_name     VARCHAR(100) NOT NULL,
    description     TEXT,
    CONSTRAINT uq_permissions_code UNIQUE (permission_code)
);

CREATE INDEX idx_permissions_module ON permissions (module_name);

CREATE TABLE role_permissions (
    role_id       UUID NOT NULL REFERENCES roles(id) ON DELETE CASCADE,
    permission_id UUID NOT NULL REFERENCES permissions(id) ON DELETE CASCADE,
    PRIMARY KEY (role_id, permission_id)
);

-- Assigns PLATFORM-scoped roles (e.g., SUPER_ADMIN, SUPPORT_OFFICER)
CREATE TABLE platform_user_roles (
    id          UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    user_id     UUID NOT NULL REFERENCES users(id) ON DELETE CASCADE,
    role_id     UUID NOT NULL REFERENCES roles(id) ON DELETE RESTRICT,
    assigned_by UUID REFERENCES users(id) ON DELETE SET NULL,
    assigned_at TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    CONSTRAINT uq_platform_user_roles UNIQUE (user_id, role_id)
);

CREATE INDEX idx_platform_user_roles_user ON platform_user_roles (user_id);

-- Assigns INSTITUTION-scoped roles within a specific school membership
CREATE TABLE membership_roles (
    id            UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    membership_id UUID NOT NULL REFERENCES institution_memberships(id) ON DELETE CASCADE,
    role_id       UUID NOT NULL REFERENCES roles(id) ON DELETE RESTRICT,
    assigned_by   UUID REFERENCES users(id) ON DELETE SET NULL,
    assigned_at   TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    CONSTRAINT uq_membership_roles UNIQUE (membership_id, role_id)
);

CREATE INDEX idx_membership_roles_membership ON membership_roles (membership_id);

-- Explicit per-membership permission GRANT / DENY overrides
CREATE TABLE user_permission_overrides (
    id            UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    membership_id UUID NOT NULL REFERENCES institution_memberships(id) ON DELETE CASCADE,
    permission_id UUID NOT NULL REFERENCES permissions(id) ON DELETE CASCADE,
    effect        VARCHAR(20) NOT NULL,
    granted_by    UUID REFERENCES users(id) ON DELETE SET NULL,
    created_at    TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    CONSTRAINT uq_user_permission_overrides UNIQUE (membership_id, permission_id),
    CONSTRAINT chk_user_permission_overrides_effect CHECK (effect IN ('GRANT', 'DENY'))
);

-- ============================================================================
-- Seed Core System Roles
-- ============================================================================
INSERT INTO roles (role_name, role_scope, description, is_system_role) VALUES
    ('SUPER_ADMIN',     'PLATFORM',    'Owner-level platform administrator with global oversight', TRUE),
    ('SUPPORT_OFFICER', 'PLATFORM',    'Platform support staff handling institutional support tickets', TRUE),
    ('SCHOOL_ADMIN',    'INSTITUTION', 'Institution administrator managing a single registered school', TRUE),
    ('TEACHER',         'INSTITUTION', 'Secondary or primary school teacher', TRUE),
    ('LECTURER',        'INSTITUTION', 'College or university lecturer', TRUE),
    ('INSTRUCTOR',      'INSTITUTION', 'Vocational or technical institution instructor', TRUE),
    ('STUDENT',         'INSTITUTION', 'Enrolled student accessing personal academic portal', TRUE),
    ('ACCOUNTANT',      'INSTITUTION', 'School finance officer managing fees, invoices, and payments', TRUE),
    ('LIBRARIAN',       'INSTITUTION', 'School librarian managing physical and digital library resources', TRUE),
    ('INVIGILATOR',     'INSTITUTION', 'Examination supervisor monitoring live examination sessions', TRUE);

-- ============================================================================
-- Seed Foundational Permissions
-- ============================================================================
INSERT INTO permissions (permission_code, permission_name, module_name, description) VALUES
    ('platform.dashboard.view',   'View Platform Dashboard',     'superadmin',    'View global platform metrics'),
    ('institution.create',        'Register Institution',        'institutions',  'Register a new educational institution'),
    ('institution.manage',        'Manage Institutions',         'institutions',  'Update, activate, or suspend institutions'),
    ('institution.settings.edit', 'Edit School Settings',        'institutions',  'Update own school branding and settings'),
    ('subscription.manage',       'Manage Subscriptions',        'subscriptions', 'Create and renew institutional subscriptions'),
    ('student.create',            'Register Student',            'students',      'Register a new student in the institution'),
    ('student.read',              'View Students',               'students',      'View authorized student records'),
    ('student.update',            'Update Student',              'students',      'Modify student profile and enrollment details'),
    ('teacher.create',            'Register Teacher',            'teachers',      'Register a new teacher or staff member'),
    ('teacher.read',              'View Teachers',               'teachers',      'View authorized teacher records'),
    ('teacher.assign',            'Assign Teaching Load',        'teachers',      'Assign teachers to classes and subjects'),
    ('academic.manage',           'Manage Academic Structure',   'academic',      'Manage academic years, terms, classes, and subjects'),
    ('attendance.record',         'Record Attendance',           'attendance',    'Take and update class/subject attendance'),
    ('examination.create',        'Create Examination',          'examinations',  'Create and schedule physical or online examinations'),
    ('marks.enter',               'Enter Marks',                 'grading',       'Enter student assessment marks for assigned classes'),
    ('marks.approve',             'Approve Marks',               'grading',       'Approve submitted student assessment marks'),
    ('results.publish',           'Publish Results',             'grading',       'Publish calculated student results'),
    ('reportcard.template.manage','Manage Report Templates',     'reports',       'Create and publish platform report card templates'),
    ('reportcard.generate',       'Generate Report Cards',       'reports',       'Generate and export student report cards'),
    ('finance.manage',            'Manage School Finance',       'finance',       'Configure fees, generate invoices, record payments'),
    ('library.manage',            'Manage Library',              'library',       'Add books, upload materials, issue and return books'),
    ('library.read',              'Access Library',              'library',       'Browse and read permitted library resources'),
    ('notification.send',         'Send Announcements',          'notifications', 'Compose and send school notifications'),
    ('audit.read',                'View Audit Logs',             'audit',         'Inspect platform or institutional audit logs'),
    ('support.manage',            'Manage Support Tickets',      'support',       'Respond to and resolve support requests');

-- Grant all permissions to SUPER_ADMIN
INSERT INTO role_permissions (role_id, permission_id)
SELECT r.id, p.id
FROM roles r
CROSS JOIN permissions p
WHERE r.role_name = 'SUPER_ADMIN';

-- Grant institutional administration permissions to SCHOOL_ADMIN
INSERT INTO role_permissions (role_id, permission_id)
SELECT r.id, p.id
FROM roles r
JOIN permissions p ON p.permission_code IN (
    'institution.settings.edit',
    'student.create', 'student.read', 'student.update',
    'teacher.create', 'teacher.read', 'teacher.assign',
    'academic.manage',
    'attendance.record',
    'examination.create',
    'marks.enter', 'marks.approve', 'results.publish',
    'reportcard.generate',
    'finance.manage',
    'library.manage', 'library.read',
    'notification.send',
    'audit.read'
)
WHERE r.role_name = 'SCHOOL_ADMIN';

-- Grant teaching permissions to TEACHER, LECTURER, INSTRUCTOR
INSERT INTO role_permissions (role_id, permission_id)
SELECT r.id, p.id
FROM roles r
JOIN permissions p ON p.permission_code IN (
    'student.read',
    'attendance.record',
    'examination.create',
    'marks.enter',
    'library.read'
)
WHERE r.role_name IN ('TEACHER', 'LECTURER', 'INSTRUCTOR');

-- Grant student permissions to STUDENT
INSERT INTO role_permissions (role_id, permission_id)
SELECT r.id, p.id
FROM roles r
JOIN permissions p ON p.permission_code IN (
    'library.read'
)
WHERE r.role_name = 'STUDENT';

-- Grant finance permissions to ACCOUNTANT
INSERT INTO role_permissions (role_id, permission_id)
SELECT r.id, p.id
FROM roles r
JOIN permissions p ON p.permission_code IN (
    'student.read',
    'finance.manage'
)
WHERE r.role_name = 'ACCOUNTANT';

-- Grant library permissions to LIBRARIAN
INSERT INTO role_permissions (role_id, permission_id)
SELECT r.id, p.id
FROM roles r
JOIN permissions p ON p.permission_code IN (
    'library.manage',
    'library.read'
)
WHERE r.role_name = 'LIBRARIAN';
