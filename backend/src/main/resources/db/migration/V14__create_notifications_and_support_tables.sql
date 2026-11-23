-- ============================================================================
-- V14: Notifications, School Announcements & Support Ticket Tables
-- (STAR-DBD-001 Sec 20 + STAR-API-001 Sec 20 & 23 + PostgreSQL RLS)
-- ============================================================================

CREATE TABLE notifications (
    id                UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    institution_id    UUID REFERENCES institutions(id) ON DELETE CASCADE,
    user_id           UUID REFERENCES users(id) ON DELETE CASCADE,
    target_audience   VARCHAR(40) NOT NULL DEFAULT 'USER',
    title             VARCHAR(200) NOT NULL,
    message           TEXT NOT NULL,
    notification_type VARCHAR(60) NOT NULL DEFAULT 'GENERAL',
    priority          VARCHAR(20) NOT NULL DEFAULT 'NORMAL',
    read_at           TIMESTAMPTZ,
    created_by        UUID REFERENCES users(id) ON DELETE SET NULL,
    created_at        TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    CONSTRAINT chk_notifications_audience CHECK (target_audience IN ('USER', 'ALL_SCHOOL', 'STUDENTS', 'TEACHERS')),
    CONSTRAINT chk_notifications_priority CHECK (priority IN ('LOW', 'NORMAL', 'HIGH'))
);

CREATE INDEX idx_notifications_user_read ON notifications (user_id, read_at);
CREATE INDEX idx_notifications_inst_created ON notifications (institution_id, created_at DESC);

CREATE TABLE support_tickets (
    id                 UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    reference_number   VARCHAR(40) NOT NULL,
    institution_id     UUID REFERENCES institutions(id) ON DELETE SET NULL,
    requester_user_id  UUID NOT NULL REFERENCES users(id) ON DELETE CASCADE,
    category           VARCHAR(80) NOT NULL,
    subject            VARCHAR(200) NOT NULL,
    description        TEXT NOT NULL,
    priority           VARCHAR(20) NOT NULL DEFAULT 'NORMAL',
    status             VARCHAR(30) NOT NULL DEFAULT 'OPEN',
    assigned_officer   UUID REFERENCES users(id) ON DELETE SET NULL,
    resolution_notes   TEXT,
    created_at         TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    resolved_at        TIMESTAMPTZ,
    CONSTRAINT uq_support_tickets_ref UNIQUE (reference_number),
    CONSTRAINT chk_support_tickets_priority CHECK (priority IN ('LOW', 'NORMAL', 'HIGH', 'URGENT')),
    CONSTRAINT chk_support_tickets_status CHECK (status IN ('OPEN', 'IN_PROGRESS', 'RESOLVED', 'CLOSED'))
);

CREATE INDEX idx_support_tickets_inst_status ON support_tickets (institution_id, status);

-- PostgreSQL Row-Level Security
ALTER TABLE notifications ENABLE ROW LEVEL SECURITY;
ALTER TABLE notifications FORCE ROW LEVEL SECURITY;
CREATE POLICY rls_notifications_tenant ON notifications
    USING (
        app_is_super_admin()
        OR institution_id = app_current_institution_id()
        OR user_id = app_current_user_id()
    )
    WITH CHECK (
        app_is_super_admin()
        OR institution_id = app_current_institution_id()
        OR user_id = app_current_user_id()
    );

ALTER TABLE support_tickets ENABLE ROW LEVEL SECURITY;
ALTER TABLE support_tickets FORCE ROW LEVEL SECURITY;
CREATE POLICY rls_support_tickets_tenant ON support_tickets
    USING (
        app_is_super_admin()
        OR institution_id = app_current_institution_id()
        OR requester_user_id = app_current_user_id()
    )
    WITH CHECK (
        app_is_super_admin()
        OR institution_id = app_current_institution_id()
        OR requester_user_id = app_current_user_id()
    );
