# STAR PLATFORM — Multi-Institution Education Management & Digital Learning Platform

**Slogan:** *Learn • Manage • Excel*  
**Architecture:** Centralized Modular Monolith (Java 21 + Spring Boot + PostgreSQL with Row-Level Security)  
**Supported Clients:** Responsive Web App (HTML5/CSS3/JS), JavaFX Desktop App, and future React Native Mobile App

---

## Project Structure

```text
STAR PLATFORM/
├── backend/              # Java 21 + Spring Boot REST API + Flyway SQL migrations
├── frontend-web/         # Responsive HTML5/CSS3/JS web client (desktop, tablet, mobile)
├── desktop-javafx/       # JavaFX desktop client (Phase 7 — communicates via REST APIs)
├── mobile-react-native/  # Future Android/iOS client (Phase 9)
├── designs/              # Official unmodified STAR PLATFORM logo & approved UI mockups
└── docs/                 # Official specification documents (SAD, DBD, API, UI/UX, Rules)
```

---

## Canonical Multi-Tenant Architecture

- **Database Tenant Identifier:** `institutions` table and `institution_id` foreign key across all school/institution-owned tables (matching `STAR-DBD-001` & `STAR-API-001` so Primary, Secondary, Vocational, Technical, College, and University institutions are supported seamlessly; the UI displays *"School"* or *"Institution"* according to each institution's type).
- **Strict Data Separation:** Enforced in three layers:
  1. **Spring Security & JWT claims** (never trusts client-supplied institution IDs without membership verification)
  2. **Backend Service authorization** (role + permission + institutional membership + teaching assignment checks)
  3. **PostgreSQL Row-Level Security (RLS)** using a restricted `star_app` runtime database role (`NOSUPERUSER NOBYPASSRLS`) separate from the `star_migrator` schema owner.

---

## Prerequisites

1. **Java 21 LTS** — Already installed at `C:\Users\user\.jdks\ms-21.0.12.1`
2. **PostgreSQL 16+** — Download from https://www.postgresql.org/download/windows/ or run `winget install PostgreSQL.PostgreSQL.16`
3. **Maven** — Included via IntelliJ IDEA or the project Maven Wrapper (`backend/mvnw.cmd`)

---

## Quick Start (Phase 1 — Backend Foundation)

### 1. Initialize PostgreSQL Database & Roles
After installing PostgreSQL, run the initialization script as the `postgres` superuser:

```powershell
psql -U postgres -f backend/scripts/init-postgres.sql
```

### 2. Configure Local Environment Variables
Copy `backend/.env.example` to `backend/.env` and update the passwords if needed.

### 3. Run Tests (Java 21)
```powershell
$env:JAVA_HOME = "C:\Users\user\.jdks\ms-21.0.12.1"
cd backend
.\mvnw.cmd test
```

### 4. Run the Spring Boot Backend
```powershell
$env:JAVA_HOME = "C:\Users\user\.jdks\ms-21.0.12.1"
cd backend
.\mvnw.cmd spring-boot:run -Dspring-boot.run.profiles=dev
```

Once running:
- **Health Endpoint:** `http://localhost:8080/api/v1/health`
- **Swagger / OpenAPI Docs:** `http://localhost:8080/swagger-ui/index.html`
- **Actuator Health:** `http://localhost:8080/actuator/health`

---

## Implemented Backend API Modules (Phases 1–6)

- **Authentication & Sessions (`/api/v1/auth/**`):** Email or school-code login (`VU-SF-1024`), JWT access tokens, rotated SHA-256 refresh tokens, session revocation, password change.
- **Super Admin (`/api/v1/super-admin/**`):** Platform dashboard, school onboarding + School Admin provisioning, logo & up-to-5 school photos upload, suspend/activate, audit logs.
- **Subscriptions (`/api/v1/subscription/**`, `/api/v1/subscriptions/**`):** Plans (`FREE_TIER`, `STANDARD_UG`, `PREMIUM_UG`), renewals, automatic `FREE_TIER` entitlement fallback on expiry.
- **School Admin Core (`/api/v1/school/dashboard`, `/api/v1/academic-**`, `/api/v1/students/**`, `/api/v1/teachers/**`):** Own-school dashboard & branding, academic years/terms/classes/subjects, students with auto Admission Numbers, teachers with auto Staff IDs & assignments.
- **Academic Modules (`/api/v1/attendance/**`, `/api/v1/examinations/**`, `/api/v1/grading-schemes/**`, `/api/v1/assessment-results/**`, `/api/v1/results/**`, `/api/v1/reports/**`):** Bulk attendance registers & percentages, conflict-checked examinations, weighted automated grading engine, and live OpenPDF Student Report Cards.
- **Finance, Library, Notifications & Support (`/api/v1/finance/**`, `/api/v1/library/**`, `/api/v1/notifications/**`, `/api/v1/support/tickets/**`):** UGX fees, invoices, Cash/Mobile Money/Bank/Online payments + PDF receipts, physical & digital library with issue/return & overdue fines, school announcements, and support tickets.

---

## Running Client Applications (Phase 7)

### Responsive Web Application (`frontend-web/`)
Serve `frontend-web/` on port `5500` (allowed in backend CORS) using VS Code Live Server or Node:
```powershell
npx serve -l 5500 frontend-web
```
Then open `http://localhost:5500` on desktop, tablet, or mobile (responsive breakpoints: `360px`, `390px`, `768px`, `1024px`, `1440px`).

### JavaFX 21 Desktop Application (`desktop-javafx/`)
```powershell
$env:JAVA_HOME = "C:\Users\user\.jdks\ms-21.0.12.1"
cd desktop-javafx
& "C:\Program Files\JetBrains\IntelliJ IDEA Community Edition 2025.2.6.2\plugins\maven\lib\maven3\bin\mvn.cmd" javafx:run
```

---

## Offline Sync, Mobile & Production Deployment (Phases 8–10)

- **Offline Sync (Phase 8):** PWA (`frontend-web/manifest.json`, `frontend-web/sw.js`), IndexedDB pending queue (`frontend-web/js/core/offlineQueue.js`), and idempotent conflict-detecting backend API (`/api/v1/sync/batches`, `V15__create_sync_tables.sql`).
- **Mobile Expansion (Phase 9):** React Native / Expo TypeScript starter in `mobile-react-native/` consuming `/api/v1`.
- **Docker, Backups & QA (Phase 10):** Production `backend/Dockerfile`, `docker-compose.yml`, PostgreSQL backup & restoration drill scripts (`backend/scripts/backup-postgres.ps1`, `restore-postgres.ps1`), and release checklist (`docs/DEPLOYMENT-AND-QA-CHECKLIST.md`).

---

## Branding Rules
- The original STAR PLATFORM logo (`designs/brand/star-platform-logo.jpg`) is permanent and must never be redesigned or altered.
- Every registered school displays its own logo, name, motto, and photos on its dashboards and never sees Super Admin personal details or other schools' records.
