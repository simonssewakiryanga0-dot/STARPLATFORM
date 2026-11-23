-- ============================================================================
-- V13: Physical & Digital Library Tables (STAR-DBD-001 Sec 17 + Library Mockups)
-- Supports ISBN, shelf locations, physical copies, digital e-books, issue/return.
-- ============================================================================

CREATE TABLE library_categories (
    id             UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    institution_id UUID NOT NULL REFERENCES institutions(id) ON DELETE CASCADE,
    category_name  VARCHAR(150) NOT NULL,
    description    TEXT,
    created_at     TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    CONSTRAINT uq_library_categories_inst_name UNIQUE (institution_id, category_name)
);

CREATE TABLE library_resources (
    id               UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    institution_id   UUID NOT NULL REFERENCES institutions(id) ON DELETE CASCADE,
    category_id      UUID REFERENCES library_categories(id) ON DELETE SET NULL,
    title            VARCHAR(255) NOT NULL,
    author           VARCHAR(200),
    isbn             VARCHAR(60),
    publisher        VARCHAR(150),
    publication_year INTEGER,
    description      TEXT,
    resource_type    VARCHAR(40) NOT NULL DEFAULT 'PHYSICAL_BOOK',
    shelf_location   VARCHAR(100),
    total_copies     INTEGER NOT NULL DEFAULT 1,
    available_copies INTEGER NOT NULL DEFAULT 1,
    cover_image_key  TEXT,
    file_key         TEXT,
    visibility       VARCHAR(30) NOT NULL DEFAULT 'INSTITUTION',
    status           VARCHAR(30) NOT NULL DEFAULT 'ACTIVE',
    uploaded_by      UUID REFERENCES users(id) ON DELETE SET NULL,
    uploaded_at      TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    CONSTRAINT chk_library_resources_type CHECK (resource_type IN ('PHYSICAL_BOOK', 'EBOOK', 'PDF', 'DOCUMENT', 'VIDEO')),
    CONSTRAINT chk_library_resources_copies CHECK (total_copies >= 0 AND available_copies >= 0 AND available_copies <= total_copies),
    CONSTRAINT chk_library_resources_status CHECK (status IN ('ACTIVE', 'ARCHIVED'))
);

CREATE INDEX idx_library_resources_inst ON library_resources (institution_id, status);

CREATE TABLE book_borrowings (
    id               UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    institution_id   UUID NOT NULL REFERENCES institutions(id) ON DELETE CASCADE,
    resource_id      UUID NOT NULL REFERENCES library_resources(id) ON DELETE RESTRICT,
    student_id       UUID NOT NULL REFERENCES students(id) ON DELETE CASCADE,
    issue_date       DATE NOT NULL DEFAULT CURRENT_DATE,
    due_date         DATE NOT NULL,
    return_date      DATE,
    return_condition VARCHAR(40),
    fine_amount      NUMERIC(12, 2) NOT NULL DEFAULT 0.00,
    status           VARCHAR(30) NOT NULL DEFAULT 'ISSUED',
    notes            TEXT,
    issued_by        UUID REFERENCES users(id) ON DELETE SET NULL,
    created_at       TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    CONSTRAINT chk_book_borrowings_dates CHECK (due_date >= issue_date),
    CONSTRAINT chk_book_borrowings_fine CHECK (fine_amount >= 0),
    CONSTRAINT chk_book_borrowings_status CHECK (status IN ('ISSUED', 'RETURNED', 'OVERDUE', 'LOST'))
);

CREATE INDEX idx_book_borrowings_inst_status ON book_borrowings (institution_id, status, due_date);

-- PostgreSQL Row-Level Security
ALTER TABLE library_categories ENABLE ROW LEVEL SECURITY;
ALTER TABLE library_categories FORCE ROW LEVEL SECURITY;
CREATE POLICY rls_library_categories_tenant ON library_categories
    USING (app_is_super_admin() OR institution_id = app_current_institution_id())
    WITH CHECK (app_is_super_admin() OR institution_id = app_current_institution_id());

ALTER TABLE library_resources ENABLE ROW LEVEL SECURITY;
ALTER TABLE library_resources FORCE ROW LEVEL SECURITY;
CREATE POLICY rls_library_resources_tenant ON library_resources
    USING (app_is_super_admin() OR institution_id = app_current_institution_id())
    WITH CHECK (app_is_super_admin() OR institution_id = app_current_institution_id());

ALTER TABLE book_borrowings ENABLE ROW LEVEL SECURITY;
ALTER TABLE book_borrowings FORCE ROW LEVEL SECURITY;
CREATE POLICY rls_book_borrowings_tenant ON book_borrowings
    USING (app_is_super_admin() OR institution_id = app_current_institution_id())
    WITH CHECK (app_is_super_admin() OR institution_id = app_current_institution_id());
