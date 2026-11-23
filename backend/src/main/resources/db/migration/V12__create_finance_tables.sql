-- ============================================================================
-- V12: School Finance Tables (UGX Fee Structures, Invoices, Payments, Expenses)
-- Matches approved School Finance & Manage Fees/Record Payment UI mockups + RLS.
-- ============================================================================

CREATE TABLE fee_structures (
    id                 UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    institution_id     UUID NOT NULL REFERENCES institutions(id) ON DELETE CASCADE,
    academic_period_id UUID REFERENCES academic_periods(id) ON DELETE SET NULL,
    academic_unit_id   UUID REFERENCES academic_units(id) ON DELETE SET NULL,
    fee_category       VARCHAR(120) NOT NULL,
    amount             NUMERIC(14, 2) NOT NULL,
    currency_code      CHAR(3) NOT NULL DEFAULT 'UGX',
    description        TEXT,
    created_at         TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    CONSTRAINT chk_fee_structures_amount CHECK (amount >= 0)
);

CREATE INDEX idx_fee_structures_inst ON fee_structures (institution_id);

CREATE TABLE student_invoices (
    id                 UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    institution_id     UUID NOT NULL REFERENCES institutions(id) ON DELETE CASCADE,
    student_id         UUID NOT NULL REFERENCES students(id) ON DELETE CASCADE,
    academic_period_id UUID REFERENCES academic_periods(id) ON DELETE SET NULL,
    invoice_number     VARCHAR(80) NOT NULL,
    fee_category       VARCHAR(120) NOT NULL,
    total_amount       NUMERIC(14, 2) NOT NULL,
    amount_paid        NUMERIC(14, 2) NOT NULL DEFAULT 0.00,
    currency_code      CHAR(3) NOT NULL DEFAULT 'UGX',
    due_date           DATE,
    status             VARCHAR(30) NOT NULL DEFAULT 'UNPAID',
    created_at         TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    CONSTRAINT uq_student_invoices_inst_no UNIQUE (institution_id, invoice_number),
    CONSTRAINT chk_student_invoices_amounts CHECK (total_amount > 0 AND amount_paid >= 0 AND amount_paid <= total_amount),
    CONSTRAINT chk_student_invoices_status CHECK (status IN ('UNPAID', 'PARTIAL', 'PAID', 'CANCELLED'))
);

CREATE INDEX idx_student_invoices_inst_student ON student_invoices (institution_id, student_id);

CREATE TABLE student_payments (
    id             UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    institution_id UUID NOT NULL REFERENCES institutions(id) ON DELETE CASCADE,
    invoice_id     UUID NOT NULL REFERENCES student_invoices(id) ON DELETE RESTRICT,
    student_id     UUID NOT NULL REFERENCES students(id) ON DELETE CASCADE,
    receipt_number VARCHAR(80) NOT NULL,
    amount_paid    NUMERIC(14, 2) NOT NULL,
    currency_code  CHAR(3) NOT NULL DEFAULT 'UGX',
    payment_method VARCHAR(40) NOT NULL,
    payment_date   DATE NOT NULL DEFAULT CURRENT_DATE,
    notes          TEXT,
    recorded_by    UUID REFERENCES users(id) ON DELETE SET NULL,
    created_at     TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    CONSTRAINT uq_student_payments_inst_receipt UNIQUE (institution_id, receipt_number),
    CONSTRAINT chk_student_payments_amount CHECK (amount_paid > 0),
    CONSTRAINT chk_student_payments_method CHECK (payment_method IN ('CASH', 'MOBILE_MONEY', 'BANK_TRANSFER', 'ONLINE'))
);

CREATE INDEX idx_student_payments_inst_date ON student_payments (institution_id, payment_date DESC);

CREATE TABLE school_expenses (
    id             UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    institution_id UUID NOT NULL REFERENCES institutions(id) ON DELETE CASCADE,
    category       VARCHAR(120) NOT NULL,
    description    TEXT NOT NULL,
    amount         NUMERIC(14, 2) NOT NULL,
    currency_code  CHAR(3) NOT NULL DEFAULT 'UGX',
    expense_date   DATE NOT NULL DEFAULT CURRENT_DATE,
    recorded_by    UUID REFERENCES users(id) ON DELETE SET NULL,
    created_at     TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    CONSTRAINT chk_school_expenses_amount CHECK (amount > 0)
);

CREATE INDEX idx_school_expenses_inst_date ON school_expenses (institution_id, expense_date DESC);

-- PostgreSQL Row-Level Security
ALTER TABLE fee_structures ENABLE ROW LEVEL SECURITY;
ALTER TABLE fee_structures FORCE ROW LEVEL SECURITY;
CREATE POLICY rls_fee_structures_tenant ON fee_structures
    USING (app_is_super_admin() OR institution_id = app_current_institution_id())
    WITH CHECK (app_is_super_admin() OR institution_id = app_current_institution_id());

ALTER TABLE student_invoices ENABLE ROW LEVEL SECURITY;
ALTER TABLE student_invoices FORCE ROW LEVEL SECURITY;
CREATE POLICY rls_student_invoices_tenant ON student_invoices
    USING (app_is_super_admin() OR institution_id = app_current_institution_id())
    WITH CHECK (app_is_super_admin() OR institution_id = app_current_institution_id());

ALTER TABLE student_payments ENABLE ROW LEVEL SECURITY;
ALTER TABLE student_payments FORCE ROW LEVEL SECURITY;
CREATE POLICY rls_student_payments_tenant ON student_payments
    USING (app_is_super_admin() OR institution_id = app_current_institution_id())
    WITH CHECK (app_is_super_admin() OR institution_id = app_current_institution_id());

ALTER TABLE school_expenses ENABLE ROW LEVEL SECURITY;
ALTER TABLE school_expenses FORCE ROW LEVEL SECURITY;
CREATE POLICY rls_school_expenses_tenant ON school_expenses
    USING (app_is_super_admin() OR institution_id = app_current_institution_id())
    WITH CHECK (app_is_super_admin() OR institution_id = app_current_institution_id());
