# STAR PLATFORM — Official Architecture, Branding & Security Rules Baseline

**Project:** STAR PLATFORM (*Learn • Manage • Excel*)  
**References:** `STAR-SAD-001`, `STAR-DBD-001`, `STAR-API-001`, `STAR-UIUX-001`, Official Blueprint, STAR PLATFORM Rules

---

## 1. Permanent Branding Rules
1. **STAR PLATFORM Identity:** Use the exact original STAR PLATFORM logo (`designs/brand/star-platform-logo.jpg`). Never redesign, recreate, distort, or replace it.
2. **Individual School Branding:** Every registered school uploads and displays its own original logo, name, motto, and up to 5 school building/gallery photographs.
3. **Visual Design System:** Royal Blue, Star Red, White, Light Transparent Blue, Glassmorphism cards, consistent glossy left sidebar with Star Red active pill and Logout button, and responsive layouts verified at `360px`, `390px`, `768px`, `1024px`, and `1440px`.

---

## 2. Strict Role & Tenant Isolation Matrix

| Information | Super Admin | School Admin | Teacher | Student | Accountant | Parent *(Future)* |
| :--- | :---: | :---: | :---: | :---: | :---: | :---: |
| All registered schools | Yes | **No** | **No** | **No** | **No** | **No** |
| Own school info & branding | Yes | Yes | Yes | Yes | Yes | Own child's school |
| All students across platform | Yes | **No** | **No** | **No** | **No** | **No** |
| Own school students | Yes | Yes | Assigned classes only | **No** | Fee-related only | **Own children only** |
| Personal results | Authorized | Own school | Assigned subjects | **Own only** | **No** | **Own children only** |
| Platform finances | Yes | **No** | **No** | **No** | **No** | **No** |
| Own school finances | Yes | Yes | **No** | Own invoices | Yes | Own children's fees |
| Platform settings & Super Admin photo/profile | Yes | **NEVER** | **NEVER** | **NEVER** | **NEVER** | **NEVER** |

---

## 3. Enforcement Layers
Hiding a UI button is **never** considered security. Every protected operation must be enforced across:
1. **Spring Security + JWT authentication** (verifying user identity & roles)
2. **Backend Service authorization** (verifying permissions, institutional membership, and teaching assignments; never trusting raw frontend `institution_id`)
3. **PostgreSQL Row-Level Security (RLS)** running under the restricted `star_app` (`NOSUPERUSER NOBYPASSRLS`) database role.
