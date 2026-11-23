# STAR PLATFORM — Phase 10 QA, Security & Production Deployment Checklist

## 1. Automated Backend Verification
Run all unit, API, security, grading, PDF, finance, library, and offline-sync tests:
```powershell
$env:JAVA_HOME = "C:\Users\user\.jdks\ms-21.0.12.1"
cd backend
.\mvnw.cmd test
```

## 2. Live PostgreSQL 18 + Row-Level Security Verification
1. Bootstrap database and least-privilege roles (`star_migrator` + `star_app`):
   ```powershell
   & "C:\Program Files\PostgreSQL\18\bin\psql.exe" -U postgres -f "backend\scripts\init-postgres.sql"
   ```
2. Start backend (`dev` profile) so Flyway applies all 15 migrations (`V1`–`V15`):
   ```powershell
   $env:JAVA_HOME = "C:\Users\user\.jdks\ms-21.0.12.1"
   cd backend
   .\mvnw.cmd spring-boot:run
   ```
3. Verify forced PostgreSQL RLS on all 27 tenant-owned tables under `star_app`:
   ```powershell
   & "C:\Program Files\PostgreSQL\18\bin\psql.exe" -U star_app -d star_platform_db -f "backend\scripts\verify-postgres-rls.sql"
   ```
   Confirm `rolsuper = f`, `rolbypassrls = f`, and every tenant table reports `rls_enabled = t` & `rls_forced = t`.

## 3. Responsive Web Verification Matrix
Inspect `frontend-web/index.html` across all required viewport widths:
- `360px` (Compact Android Phone) — Slide-out drawer, 1-column KPI cards, zero horizontal overflow
- `390px` (Standard Smartphone) — Touch-friendly 42px+ controls, scrollable data tables
- `768px` (Tablet) — Collapsible sidebar, 2-column KPI grid
- `1024px` (Small Laptop) — Persistent sidebar, 2-column content layout
- `1440px` (Desktop) — Full 4-column KPI bar, 2:1 dashboard panels

## 4. Backup & Recovery Targets (STAR-DBD-001 Section 26)
- **RPO (Recovery Point Objective):** ≤ 24 hours (daily automated `backup-postgres.ps1` + WAL archiving in production)
- **RTO (Recovery Time Objective):** ≤ 1 hour via `restore-postgres.ps1`
- **Mandatory Monthly Restoration Drill:** Run `restore-postgres.ps1` into `star_platform_restore_drill` and verify row counts + RLS policies.

## 5. Production Release Checklist
- [ ] Replace all `change_me_*` passwords and `JWT_SECRET` in `.env` (never commit `.env`)
- [ ] Enable HTTPS reverse proxy (TLS 1.3 via Nginx/Caddy/Cloudflare)
- [ ] Configure S3-compatible object storage for school logos, photos, library files, and PDFs
- [ ] Restrict `/actuator/*` endpoints behind internal admin network rules
- [ ] Verify Super Admin personal details & platform totals never appear in School Admin, Teacher, or Student responses
