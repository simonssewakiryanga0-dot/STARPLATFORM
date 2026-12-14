import { apiRequest } from "../core/apiClient.js";
import { authStore } from "../core/authStore.js";
import { escapeHtml } from "../components/modal.js";
import { showToast } from "../components/toast.js";

/**
 * Exact backend enums from AcademicYear, AcademicPeriod, AcademicUnit, and Subject entities.
 */
const YEAR_STATUSES = [
    { value: "PLANNED", label: "Planned", badge: "badge-warning" },
    { value: "ACTIVE", label: "Active", badge: "badge-success" },
    { value: "COMPLETED", label: "Completed", badge: "badge-info" }
];

const PERIOD_TYPES = [
    { value: "TERM", label: "Term" },
    { value: "SEMESTER", label: "Semester" },
    { value: "TRIMESTER", label: "Trimester" },
    { value: "QUARTER", label: "Quarter" }
];

const UNIT_TYPES = [
    { value: "CLASS", label: "Class" },
    { value: "STREAM", label: "Stream" },
    { value: "DEPARTMENT", label: "Department" },
    { value: "PROGRAMME", label: "Programme" },
    { value: "FACULTY", label: "Faculty" },
    { value: "COHORT", label: "Cohort" },
    { value: "TRADE_GROUP", label: "Trade Group" }
];

const ACTIVE_INACTIVE_STATUSES = [
    { value: "ACTIVE", label: "Active", badge: "badge-success" },
    { value: "INACTIVE", label: "Inactive", badge: "badge-danger" }
];

const SUBJECT_TYPES = [
    { value: "SUBJECT", label: "Subject" },
    { value: "COURSE", label: "Course" },
    { value: "MODULE", label: "Module" }
];

const SUBJECT_CATEGORIES = [
    { value: "CORE", label: "Core", badge: "badge-info" },
    { value: "ELECTIVE", label: "Elective", badge: "badge-warning" },
    { value: "OPTIONAL", label: "Optional", badge: "badge-success" }
];

function formatUnitLabel(unit) {
    if (!unit) return "Unknown Unit";
    const stream = unit.streamName ? ` (${unit.streamName})` : "";
    return `${unit.unitCode} — ${unit.unitName}${stream}`;
}

function statusBadge(list, value) {
    const meta = list.find((item) => item.value === value) || { label: value || "-", badge: "badge-info" };
    return `<span class="badge ${meta.badge}">${escapeHtml(meta.label)}</span>`;
}

function labelOf(list, value) {
    const meta = list.find((item) => item.value === value);
    return meta ? meta.label : (value || "-");
}

export async function renderClassesView() {
    return renderAcademicsView("units");
}

export async function renderSubjectsView() {
    return renderAcademicsView("subjects");
}

/**
 * Interactive School Admin Academic Setup & Structure Module.
 * Uses ONLY verified existing Spring Boot REST endpoints under /api/v1:
 *  - GET   /api/v1/academic-years
 *  - POST  /api/v1/academic-years
 *  - GET   /api/v1/academic-periods (optional ?academicYearId=)
 *  - POST  /api/v1/academic-periods
 *  - GET   /api/v1/academic-units
 *  - POST  /api/v1/academic-units
 *  - PATCH /api/v1/academic-units/{id}
 *  - GET   /api/v1/subjects
 *  - POST  /api/v1/subjects
 *  - GET   /api/v1/academic-units/{id}/subjects
 *  - POST  /api/v1/academic-units/{id}/subjects
 */
async function renderAcademicsView(initialTab = "units") {
    const user = authStore.getUser();
    const schoolName = user?.institution?.name || "Your School";

    if (authStore.isDemoMode() || !authStore.getAccessToken()) {
        return {
            html: `
                <section class="hero-banner">
                    <div>
                        <h2>Academic Setup &amp; Structure — ${escapeHtml(schoolName)}</h2>
                        <p>Manage academic years, terms/semesters, classes &amp; streams, subjects, and class-subject curriculum.</p>
                    </div>
                </section>
                <div class="glass-card">
                    <div class="card-header"><h3>Live Backend Login Required</h3></div>
                    <div class="card-body">
                        <div class="academics-alert warning" role="alert">
                            Sign in with a live School Admin account connected to the Spring Boot backend to configure academic years, terms, classes, and subjects for your school.
                        </div>
                    </div>
                </div>
            `
        };
    }

    return {
        html: `
            <section class="hero-banner">
                <div>
                    <h2>Academic Setup &amp; Structure</h2>
                    <p>Configure classes &amp; academic units, subjects, class curriculum assignments, academic years, and terms for ${escapeHtml(schoolName)} (strictly isolated to your school).</p>
                </div>
                <button type="button" class="btn btn-ghost" id="aca-refresh-btn">🔄 Refresh All</button>
            </section>

            <section class="kpi-grid" aria-live="polite">
                <div class="kpi-card blue"><div class="kpi-icon">🏛️</div><div><div class="kpi-value" id="aca-kpi-units">0</div><div class="kpi-label">Classes &amp; Academic Units</div></div></div>
                <div class="kpi-card green"><div class="kpi-icon">📚</div><div><div class="kpi-value" id="aca-kpi-subjects">0</div><div class="kpi-label">Configured Subjects</div></div></div>
                <div class="kpi-card purple"><div class="kpi-icon">📅</div><div><div class="kpi-value" id="aca-kpi-years">0</div><div class="kpi-label">Academic Years</div></div></div>
                <div class="kpi-card orange"><div class="kpi-icon">🗓️</div><div><div class="kpi-value" id="aca-kpi-periods">0</div><div class="kpi-label">Terms / Semesters</div></div></div>
            </section>

            <div id="aca-banner-area"></div>

            <div class="academics-tabs" role="tablist" aria-label="Academic Setup Sections">
                <button type="button" class="academics-tab ${initialTab === "units" ? "active" : ""}" data-aca-tab="units" role="tab" aria-selected="${initialTab === "units"}">🏛️ Classes &amp; Units</button>
                <button type="button" class="academics-tab ${initialTab === "subjects" ? "active" : ""}" data-aca-tab="subjects" role="tab" aria-selected="${initialTab === "subjects"}">📚 Subjects &amp; Courses</button>
                <button type="button" class="academics-tab" data-aca-tab="curriculum" role="tab" aria-selected="false">🔗 Class-Subject Curriculum</button>
                <button type="button" class="academics-tab" data-aca-tab="calendar" role="tab" aria-selected="false">📅 Academic Years &amp; Terms</button>
            </div>

            <!-- TAB 1: Classes & Academic Units -->
            <div class="academics-panel" data-aca-panel="units" style="${initialTab === "units" ? "" : "display:none;"}">
                <div class="grid-2-1" style="margin-bottom:18px;">
                    <div class="glass-card">
                        <div class="card-header">
                            <h3>🏛️ Classes &amp; Academic Units</h3>
                            <span class="badge badge-info" id="aca-units-count-badge">0 units</span>
                        </div>
                        <div class="card-body">
                            <div class="toolbar">
                                <div class="toolbar-filters">
                                    <input class="form-control" id="aca-unit-search" placeholder="Search code, name, level, stream..." style="max-width:260px;">
                                    <select class="form-control" id="aca-unit-filter-type" style="max-width:170px;">
                                        <option value="">All Types</option>
                                        ${UNIT_TYPES.map((t) => `<option value="${t.value}">${escapeHtml(t.label)}</option>`).join("")}
                                    </select>
                                    <select class="form-control" id="aca-unit-filter-status" style="max-width:150px;">
                                        <option value="">All Statuses</option>
                                        ${ACTIVE_INACTIVE_STATUSES.map((s) => `<option value="${s.value}">${escapeHtml(s.label)}</option>`).join("")}
                                    </select>
                                </div>
                            </div>
                            <div id="aca-units-table-container">
                                <div class="empty-state">Loading classes &amp; academic units...</div>
                            </div>
                        </div>
                    </div>

                    <div class="glass-card">
                        <div class="card-header"><h3>➕ Create Class / Unit</h3></div>
                        <div class="card-body">
                            <form id="aca-create-unit-form" novalidate>
                                <div class="form-grid">
                                    <div class="form-group">
                                        <label class="form-label" for="aca-new-unit-code">Unit Code <span class="req">*</span></label>
                                        <input class="form-control" id="aca-new-unit-code" name="unitCode" maxlength="60" required placeholder="e.g. S2-A">
                                    </div>
                                    <div class="form-group">
                                        <label class="form-label" for="aca-new-unit-type">Unit Type <span class="req">*</span></label>
                                        <select class="form-control" id="aca-new-unit-type" name="unitType" required>
                                            ${UNIT_TYPES.map((t) => `<option value="${t.value}">${escapeHtml(t.label)}</option>`).join("")}
                                        </select>
                                    </div>
                                </div>
                                <div class="form-group">
                                    <label class="form-label" for="aca-new-unit-name">Unit Name <span class="req">*</span></label>
                                    <input class="form-control" id="aca-new-unit-name" name="unitName" maxlength="200" required placeholder="e.g. Senior Two">
                                </div>
                                <div class="form-grid">
                                    <div class="form-group">
                                        <label class="form-label" for="aca-new-unit-level">Academic Level</label>
                                        <input class="form-control" id="aca-new-unit-level" name="academicLevel" maxlength="100" placeholder="e.g. O-Level">
                                    </div>
                                    <div class="form-group">
                                        <label class="form-label" for="aca-new-unit-stream">Stream</label>
                                        <input class="form-control" id="aca-new-unit-stream" name="streamName" maxlength="60" placeholder="e.g. A">
                                    </div>
                                </div>
                                <div class="form-grid">
                                    <div class="form-group">
                                        <label class="form-label" for="aca-new-unit-cap">Capacity</label>
                                        <input class="form-control" type="number" id="aca-new-unit-cap" name="capacity" min="1" step="1" value="45">
                                    </div>
                                    <div class="form-group">
                                        <label class="form-label" for="aca-new-unit-parent">Parent Unit (Optional)</label>
                                        <select class="form-control" id="aca-new-unit-parent" name="parentUnitId">
                                            <option value="">None (Top-Level)</option>
                                        </select>
                                    </div>
                                </div>
                                <div class="form-group">
                                    <label class="form-label" for="aca-new-unit-desc">Description</label>
                                    <input class="form-control" id="aca-new-unit-desc" name="description" placeholder="Optional notes">
                                </div>
                                <button type="submit" class="btn btn-success btn-block" id="aca-create-unit-btn">✔ Create Class / Unit</button>
                            </form>
                        </div>
                    </div>
                </div>

                <!-- Inline Edit Unit Card (PATCH /api/v1/academic-units/{id}) -->
                <div class="glass-card" id="aca-edit-unit-card" style="display:none;">
                    <div class="card-header">
                        <h3 id="aca-edit-unit-title">✏️ Edit Academic Unit</h3>
                        <button type="button" class="btn btn-ghost btn-sm" id="aca-close-edit-unit-btn">✖ Close</button>
                    </div>
                    <div class="card-body">
                        <form id="aca-edit-unit-form" novalidate>
                            <input type="hidden" id="aca-edit-unit-id" name="id">
                            <div class="form-grid">
                                <div class="form-group">
                                    <label class="form-label" for="aca-edit-unit-name">Unit Name <span class="req">*</span></label>
                                    <input class="form-control" id="aca-edit-unit-name" name="unitName" maxlength="200" required>
                                </div>
                                <div class="form-group">
                                    <label class="form-label" for="aca-edit-unit-level">Academic Level</label>
                                    <input class="form-control" id="aca-edit-unit-level" name="academicLevel" maxlength="100">
                                </div>
                                <div class="form-group">
                                    <label class="form-label" for="aca-edit-unit-stream">Stream</label>
                                    <input class="form-control" id="aca-edit-unit-stream" name="streamName" maxlength="60">
                                </div>
                                <div class="form-group">
                                    <label class="form-label" for="aca-edit-unit-cap">Capacity</label>
                                    <input class="form-control" type="number" id="aca-edit-unit-cap" name="capacity" min="1" step="1">
                                </div>
                                <div class="form-group">
                                    <label class="form-label" for="aca-edit-unit-status">Status</label>
                                    <select class="form-control" id="aca-edit-unit-status" name="status">
                                        ${ACTIVE_INACTIVE_STATUSES.map((s) => `<option value="${s.value}">${escapeHtml(s.label)}</option>`).join("")}
                                    </select>
                                </div>
                                <div class="form-group">
                                    <label class="form-label" for="aca-edit-unit-desc">Description</label>
                                    <input class="form-control" id="aca-edit-unit-desc" name="description">
                                </div>
                            </div>
                            <button type="submit" class="btn btn-primary" id="aca-save-edit-unit-btn">💾 Save Unit Changes</button>
                        </form>
                    </div>
                </div>
            </div>

            <!-- TAB 2: Subjects & Courses -->
            <div class="academics-panel" data-aca-panel="subjects" style="${initialTab === "subjects" ? "" : "display:none;"}">
                <div class="grid-2-1">
                    <div class="glass-card">
                        <div class="card-header">
                            <h3>📚 School Subjects &amp; Courses</h3>
                            <span class="badge badge-info" id="aca-subjects-count-badge">0 subjects</span>
                        </div>
                        <div class="card-body">
                            <div class="toolbar">
                                <div class="toolbar-filters">
                                    <input class="form-control" id="aca-subj-search" placeholder="Search code or subject name..." style="max-width:260px;">
                                    <select class="form-control" id="aca-subj-filter-cat" style="max-width:160px;">
                                        <option value="">All Categories</option>
                                        ${SUBJECT_CATEGORIES.map((c) => `<option value="${c.value}">${escapeHtml(c.label)}</option>`).join("")}
                                    </select>
                                    <select class="form-control" id="aca-subj-filter-type" style="max-width:150px;">
                                        <option value="">All Types</option>
                                        ${SUBJECT_TYPES.map((t) => `<option value="${t.value}">${escapeHtml(t.label)}</option>`).join("")}
                                    </select>
                                </div>
                            </div>
                            <div id="aca-subjects-table-container">
                                <div class="empty-state">Loading subjects...</div>
                            </div>
                        </div>
                    </div>

                    <div class="glass-card">
                        <div class="card-header"><h3>➕ Create New Subject</h3></div>
                        <div class="card-body">
                            <form id="aca-create-subject-form" novalidate>
                                <div class="form-grid">
                                    <div class="form-group">
                                        <label class="form-label" for="aca-new-subj-code">Subject Code <span class="req">*</span></label>
                                        <input class="form-control" id="aca-new-subj-code" name="subjectCode" maxlength="60" required placeholder="e.g. ENG-101">
                                    </div>
                                    <div class="form-group">
                                        <label class="form-label" for="aca-new-subj-type">Type</label>
                                        <select class="form-control" id="aca-new-subj-type" name="subjectType">
                                            ${SUBJECT_TYPES.map((t) => `<option value="${t.value}">${escapeHtml(t.label)}</option>`).join("")}
                                        </select>
                                    </div>
                                </div>
                                <div class="form-group">
                                    <label class="form-label" for="aca-new-subj-name">Subject Name <span class="req">*</span></label>
                                    <input class="form-control" id="aca-new-subj-name" name="subjectName" maxlength="200" required placeholder="e.g. English Language">
                                </div>
                                <div class="form-grid">
                                    <div class="form-group">
                                        <label class="form-label" for="aca-new-subj-cat">Category</label>
                                        <select class="form-control" id="aca-new-subj-cat" name="category">
                                            ${SUBJECT_CATEGORIES.map((c) => `<option value="${c.value}">${escapeHtml(c.label)}</option>`).join("")}
                                        </select>
                                    </div>
                                    <div class="form-group">
                                        <label class="form-label" for="aca-new-subj-periods">Weekly Periods</label>
                                        <input class="form-control" type="number" id="aca-new-subj-periods" name="weeklyPeriods" min="1" step="1" placeholder="e.g. 5">
                                    </div>
                                </div>
                                <div class="form-grid">
                                    <div class="form-group">
                                        <label class="form-label" for="aca-new-subj-max">Maximum Marks</label>
                                        <input class="form-control" type="number" id="aca-new-subj-max" name="maximumMarks" min="1" step="1" value="100">
                                    </div>
                                    <div class="form-group">
                                        <label class="form-label" for="aca-new-subj-pass">Pass Mark</label>
                                        <input class="form-control" type="number" id="aca-new-subj-pass" name="passMark" min="0" step="1" value="50">
                                    </div>
                                </div>
                                <div class="form-grid">
                                    <div class="form-group">
                                        <label class="form-label" for="aca-new-subj-ca">CA Weight % <span class="req">*</span></label>
                                        <input class="form-control" type="number" id="aca-new-subj-ca" name="caWeightPercentage" min="0" max="100" step="1" value="40" required>
                                    </div>
                                    <div class="form-group">
                                        <label class="form-label" for="aca-new-subj-exam">Exam Weight % <span class="req">*</span></label>
                                        <input class="form-control" type="number" id="aca-new-subj-exam" name="examWeightPercentage" min="0" max="100" step="1" value="60" required>
                                    </div>
                                </div>
                                <div class="form-grid">
                                    <div class="form-group">
                                        <label class="form-label" for="aca-new-subj-credits">Credit Units (Optional)</label>
                                        <input class="form-control" type="number" id="aca-new-subj-credits" name="creditUnits" min="0" step="0.5" placeholder="e.g. 3">
                                    </div>
                                    <div class="form-group">
                                        <label class="form-label" for="aca-new-subj-desc">Description</label>
                                        <input class="form-control" id="aca-new-subj-desc" name="description" placeholder="Optional syllabus summary">
                                    </div>
                                </div>
                                <button type="submit" class="btn btn-success btn-block" id="aca-create-subject-btn">✔ Save Subject</button>
                            </form>
                        </div>
                    </div>
                </div>
            </div>

            <!-- TAB 3: Class-Subject Curriculum Assignments -->
            <div class="academics-panel" data-aca-panel="curriculum" style="display:none;">
                <div class="grid-2-1">
                    <div class="glass-card">
                        <div class="card-header">
                            <h3>🔗 Assigned Subjects for Class</h3>
                            <span class="badge badge-info" id="aca-curr-count-badge">0 assigned</span>
                        </div>
                        <div class="card-body">
                            <div class="toolbar">
                                <div class="toolbar-filters">
                                    <select class="form-control" id="aca-curr-unit-select" style="max-width:280px;">
                                        <option value="">Select class / unit...</option>
                                    </select>
                                    <select class="form-control" id="aca-curr-year-filter" style="max-width:220px;">
                                        <option value="">All Academic Years</option>
                                    </select>
                                </div>
                            </div>
                            <div id="aca-curr-table-container">
                                <div class="empty-state">Select a class to inspect its assigned subjects.</div>
                            </div>
                        </div>
                    </div>

                    <div class="glass-card">
                        <div class="card-header"><h3>➕ Assign Subject to Class</h3></div>
                        <div class="card-body">
                            <form id="aca-assign-subject-form" novalidate>
                                <div class="form-group">
                                    <label class="form-label" for="aca-asg-unit">Class / Unit <span class="req">*</span></label>
                                    <select class="form-control" id="aca-asg-unit" name="academicUnitId" required>
                                        <option value="">Select class...</option>
                                    </select>
                                </div>
                                <div class="form-group">
                                    <label class="form-label" for="aca-asg-year">Academic Year <span class="req">*</span></label>
                                    <select class="form-control" id="aca-asg-year" name="academicYearId" required>
                                        <option value="">Select academic year...</option>
                                    </select>
                                </div>
                                <div class="form-group">
                                    <label class="form-label" for="aca-asg-subject">Subject <span class="req">*</span></label>
                                    <select class="form-control" id="aca-asg-subject" name="subjectId" required>
                                        <option value="">Select subject...</option>
                                    </select>
                                </div>
                                <div class="form-group">
                                    <label class="attendance-checkbox-label">
                                        <input type="checkbox" id="aca-asg-required" name="required" checked>
                                        <span>Compulsory / Required Subject for this Class</span>
                                    </label>
                                </div>
                                <div id="aca-asg-dup-warning" class="academics-alert warning" style="display:none;margin-bottom:12px;"></div>
                                <button type="submit" class="btn btn-primary btn-block" id="aca-asg-submit-btn">🔗 Assign Subject</button>
                            </form>
                        </div>
                    </div>
                </div>
            </div>

            <!-- TAB 4: Academic Years & Terms/Periods -->
            <div class="academics-panel" data-aca-panel="calendar" style="display:none;">
                <div class="grid-2">
                    <div class="glass-card">
                        <div class="card-header">
                            <h3>📅 Academic Years</h3>
                            <span class="badge badge-info" id="aca-years-count-badge">0 years</span>
                        </div>
                        <div class="card-body">
                            <form id="aca-create-year-form" novalidate style="margin-bottom:18px;">
                                <div class="form-grid">
                                    <div class="form-group">
                                        <label class="form-label" for="aca-new-year-name">Academic Year Name <span class="req">*</span></label>
                                        <input class="form-control" id="aca-new-year-name" name="yearName" maxlength="50" required placeholder="e.g. 2027-2028">
                                    </div>
                                    <div class="form-group">
                                        <label class="form-label" for="aca-new-year-status">Status</label>
                                        <select class="form-control" id="aca-new-year-status" name="status">
                                            ${YEAR_STATUSES.map((s) => `<option value="${s.value}">${escapeHtml(s.label)}</option>`).join("")}
                                        </select>
                                    </div>
                                    <div class="form-group">
                                        <label class="form-label" for="aca-new-year-start">Start Date <span class="req">*</span></label>
                                        <input class="form-control" type="date" id="aca-new-year-start" name="startDate" required>
                                    </div>
                                    <div class="form-group">
                                        <label class="form-label" for="aca-new-year-end">End Date <span class="req">*</span></label>
                                        <input class="form-control" type="date" id="aca-new-year-end" name="endDate" required>
                                    </div>
                                </div>
                                <button type="submit" class="btn btn-primary btn-block" id="aca-create-year-btn">➕ Create Academic Year</button>
                            </form>
                            <div id="aca-years-table-container">
                                <div class="empty-state">Loading academic years...</div>
                            </div>
                        </div>
                    </div>

                    <div class="glass-card">
                        <div class="card-header">
                            <h3>🗓️ Terms / Semesters (Academic Periods)</h3>
                            <span class="badge badge-info" id="aca-periods-count-badge">0 periods</span>
                        </div>
                        <div class="card-body">
                            <form id="aca-create-period-form" novalidate style="margin-bottom:18px;">
                                <div class="form-grid">
                                    <div class="form-group">
                                        <label class="form-label" for="aca-new-per-year">Academic Year <span class="req">*</span></label>
                                        <select class="form-control" id="aca-new-per-year" name="academicYearId" required>
                                            <option value="">Select academic year...</option>
                                        </select>
                                    </div>
                                    <div class="form-group">
                                        <label class="form-label" for="aca-new-per-name">Period Name <span class="req">*</span></label>
                                        <input class="form-control" id="aca-new-per-name" name="periodName" maxlength="100" required placeholder="e.g. Term 2">
                                    </div>
                                    <div class="form-group">
                                        <label class="form-label" for="aca-new-per-type">Period Type</label>
                                        <select class="form-control" id="aca-new-per-type" name="periodType">
                                            ${PERIOD_TYPES.map((t) => `<option value="${t.value}">${escapeHtml(t.label)}</option>`).join("")}
                                        </select>
                                    </div>
                                    <div class="form-group">
                                        <label class="form-label" for="aca-new-per-status">Status</label>
                                        <select class="form-control" id="aca-new-per-status" name="status">
                                            ${YEAR_STATUSES.map((s) => `<option value="${s.value}">${escapeHtml(s.label)}</option>`).join("")}
                                        </select>
                                    </div>
                                    <div class="form-group">
                                        <label class="form-label" for="aca-new-per-start">Start Date <span class="req">*</span></label>
                                        <input class="form-control" type="date" id="aca-new-per-start" name="startDate" required>
                                    </div>
                                    <div class="form-group">
                                        <label class="form-label" for="aca-new-per-end">End Date <span class="req">*</span></label>
                                        <input class="form-control" type="date" id="aca-new-per-end" name="endDate" required>
                                    </div>
                                </div>
                                <button type="submit" class="btn btn-primary btn-block" id="aca-create-period-btn">➕ Create Term / Period</button>
                            </form>
                            <div class="form-group" style="margin-bottom:10px;">
                                <select class="form-control" id="aca-period-filter-year" style="max-width:240px;">
                                    <option value="">Show Periods for All Years</option>
                                </select>
                            </div>
                            <div id="aca-periods-table-container">
                                <div class="empty-state">Loading academic periods...</div>
                            </div>
                        </div>
                    </div>
                </div>
            </div>
        `,
        bind: (root) => bindAcademicsView(root, initialTab)
    };
}

function bindAcademicsView(root, initialTab) {
    const state = {
        years: [],
        yearMap: new Map(),
        periods: [],
        units: [],
        unitMap: new Map(),
        subjects: [],
        subjectMap: new Map(),
        unitSubjects: [],
        activeTab: initialTab
    };

    const bannerArea = root.querySelector("#aca-banner-area");
    const refreshBtn = root.querySelector("#aca-refresh-btn");

    // KPIs
    const kpiUnits = root.querySelector("#aca-kpi-units");
    const kpiSubjects = root.querySelector("#aca-kpi-subjects");
    const kpiYears = root.querySelector("#aca-kpi-years");
    const kpiPeriods = root.querySelector("#aca-kpi-periods");

    // Units tab
    const unitsCountBadge = root.querySelector("#aca-units-count-badge");
    const unitSearch = root.querySelector("#aca-unit-search");
    const unitFilterType = root.querySelector("#aca-unit-filter-type");
    const unitFilterStatus = root.querySelector("#aca-unit-filter-status");
    const unitsTableContainer = root.querySelector("#aca-units-table-container");
    const createUnitForm = root.querySelector("#aca-create-unit-form");
    const newUnitParentSelect = root.querySelector("#aca-new-unit-parent");
    const createUnitBtn = root.querySelector("#aca-create-unit-btn");

    const editUnitCard = root.querySelector("#aca-edit-unit-card");
    const editUnitTitle = root.querySelector("#aca-edit-unit-title");
    const closeEditUnitBtn = root.querySelector("#aca-close-edit-unit-btn");
    const editUnitForm = root.querySelector("#aca-edit-unit-form");
    const saveEditUnitBtn = root.querySelector("#aca-save-edit-unit-btn");

    // Subjects tab
    const subjectsCountBadge = root.querySelector("#aca-subjects-count-badge");
    const subjSearch = root.querySelector("#aca-subj-search");
    const subjFilterCat = root.querySelector("#aca-subj-filter-cat");
    const subjFilterType = root.querySelector("#aca-subj-filter-type");
    const subjectsTableContainer = root.querySelector("#aca-subjects-table-container");
    const createSubjectForm = root.querySelector("#aca-create-subject-form");
    const createSubjectBtn = root.querySelector("#aca-create-subject-btn");

    // Curriculum tab
    const currCountBadge = root.querySelector("#aca-curr-count-badge");
    const currUnitSelect = root.querySelector("#aca-curr-unit-select");
    const currYearFilter = root.querySelector("#aca-curr-year-filter");
    const currTableContainer = root.querySelector("#aca-curr-table-container");
    const assignSubjForm = root.querySelector("#aca-assign-subject-form");
    const asgUnitSelect = root.querySelector("#aca-asg-unit");
    const asgYearSelect = root.querySelector("#aca-asg-year");
    const asgSubjectSelect = root.querySelector("#aca-asg-subject");
    const asgRequiredCheck = root.querySelector("#aca-asg-required");
    const asgDupWarning = root.querySelector("#aca-asg-dup-warning");
    const asgSubmitBtn = root.querySelector("#aca-asg-submit-btn");

    // Calendar tab
    const yearsCountBadge = root.querySelector("#aca-years-count-badge");
    const createYearForm = root.querySelector("#aca-create-year-form");
    const createYearBtn = root.querySelector("#aca-create-year-btn");
    const yearsTableContainer = root.querySelector("#aca-years-table-container");

    const periodsCountBadge = root.querySelector("#aca-periods-count-badge");
    const createPeriodForm = root.querySelector("#aca-create-period-form");
    const newPerYearSelect = root.querySelector("#aca-new-per-year");
    const createPeriodBtn = root.querySelector("#aca-create-period-btn");
    const periodFilterYear = root.querySelector("#aca-period-filter-year");
    const periodsTableContainer = root.querySelector("#aca-periods-table-container");

    function showBanner(type, message) {
        if (!message) {
            bannerArea.innerHTML = "";
            return;
        }
        bannerArea.innerHTML = `<div class="academics-alert ${type}" role="alert">${escapeHtml(message)}</div>`;
    }

    function activateTab(tabName) {
        state.activeTab = tabName;
        root.querySelectorAll("[data-aca-tab]").forEach((btn) => {
            const active = btn.dataset.acaTab === tabName;
            btn.classList.toggle("active", active);
            btn.setAttribute("aria-selected", active ? "true" : "false");
        });
        root.querySelectorAll("[data-aca-panel]").forEach((panel) => {
            panel.style.display = panel.dataset.acaPanel === tabName ? "" : "none";
        });
    }

    function yearName(yearId) {
        const y = state.yearMap.get(yearId);
        return y ? `${y.yearName} (${y.status})` : `Year (${String(yearId || "").slice(0, 8)}...)`;
    }

    function renderKpis() {
        kpiUnits.textContent = String(state.units.length);
        kpiSubjects.textContent = String(state.subjects.length);
        kpiYears.textContent = String(state.years.length);
        kpiPeriods.textContent = String(state.periods.length);
    }

    function populateDropdowns() {
        const unitOpts = state.units.map((u) => `<option value="${escapeHtml(u.id)}">${escapeHtml(formatUnitLabel(u))}</option>`).join("");
        const yearOpts = state.years.map((y) => `<option value="${escapeHtml(y.id)}">${escapeHtml(y.yearName)} (${escapeHtml(y.status)})</option>`).join("");
        const subjOpts = state.subjects.map((s) => `<option value="${escapeHtml(s.id)}">${escapeHtml(s.subjectCode)} — ${escapeHtml(s.subjectName)}</option>`).join("");

        const prevCurrUnit = currUnitSelect.value;
        const prevAsgUnit = asgUnitSelect.value;
        const prevAsgYear = asgYearSelect.value;
        const prevPerYear = newPerYearSelect.value;

        newUnitParentSelect.innerHTML = `<option value="">None (Top-Level)</option>` + unitOpts;
        currUnitSelect.innerHTML = state.units.length === 0 ? `<option value="">No classes created yet</option>` : unitOpts;
        asgUnitSelect.innerHTML = state.units.length === 0 ? `<option value="">No classes created yet</option>` : unitOpts;

        currYearFilter.innerHTML = `<option value="">All Academic Years</option>` + yearOpts;
        asgYearSelect.innerHTML = state.years.length === 0 ? `<option value="">No academic years yet</option>` : yearOpts;
        newPerYearSelect.innerHTML = state.years.length === 0 ? `<option value="">No academic years yet</option>` : yearOpts;
        periodFilterYear.innerHTML = `<option value="">Show Periods for All Years</option>` + yearOpts;

        asgSubjectSelect.innerHTML = state.subjects.length === 0 ? `<option value="">No subjects created yet</option>` : subjOpts;

        if (prevCurrUnit && state.unitMap.has(prevCurrUnit)) currUnitSelect.value = prevCurrUnit;
        if (prevAsgUnit && state.unitMap.has(prevAsgUnit)) asgUnitSelect.value = prevAsgUnit;

        const activeYear = state.years.find((y) => y.status === "ACTIVE") || state.years[0];
        if (prevAsgYear && state.yearMap.has(prevAsgYear)) asgYearSelect.value = prevAsgYear;
        else if (activeYear) asgYearSelect.value = activeYear.id;

        if (prevPerYear && state.yearMap.has(prevPerYear)) newPerYearSelect.value = prevPerYear;
        else if (activeYear) newPerYearSelect.value = activeYear.id;
    }

    function openEditUnitForm(unit) {
        editUnitCard.style.display = "block";
        editUnitTitle.textContent = `✏️ Edit ${unit.unitCode} — ${unit.unitName}`;
        root.querySelector("#aca-edit-unit-id").value = unit.id;
        root.querySelector("#aca-edit-unit-name").value = unit.unitName || "";
        root.querySelector("#aca-edit-unit-level").value = unit.academicLevel || "";
        root.querySelector("#aca-edit-unit-stream").value = unit.streamName || "";
        root.querySelector("#aca-edit-unit-cap").value = unit.capacity != null ? String(unit.capacity) : "";
        root.querySelector("#aca-edit-unit-status").value = unit.status || "ACTIVE";
        root.querySelector("#aca-edit-unit-desc").value = unit.description || "";
        root.querySelector("#aca-edit-unit-name").focus();
    }

    function renderUnitsTable() {
        const q = (unitSearch.value || "").trim().toLowerCase();
        const typeFilter = unitFilterType.value;
        const statusFilter = unitFilterStatus.value;

        const filtered = state.units.filter((u) => {
            if (typeFilter && u.unitType !== typeFilter) return false;
            if (statusFilter && u.status !== statusFilter) return false;
            if (q) {
                const hay = [u.unitCode, u.unitName, u.unitType, u.academicLevel, u.streamName, u.description].filter(Boolean).join(" ").toLowerCase();
                if (!hay.includes(q)) return false;
            }
            return true;
        });

        unitsCountBadge.textContent = `${filtered.length} ${filtered.length === 1 ? "unit" : "units"}`;
        if (filtered.length === 0) {
            unitsTableContainer.innerHTML = `<div class="empty-state">${state.units.length === 0 ? "No classes or academic units configured yet. Create your first class on the right." : "No academic units match your search or filters."}</div>`;
            return;
        }

        unitsTableContainer.innerHTML = `
            <div class="table-responsive">
                <table class="data-table">
                    <thead>
                        <tr>
                            <th>Code &amp; Name</th>
                            <th>Type</th>
                            <th>Level / Stream</th>
                            <th>Capacity</th>
                            <th>Status</th>
                            <th>Actions</th>
                        </tr>
                    </thead>
                    <tbody>
                        ${filtered.map((u) => {
                            const parent = u.parentUnitId ? state.unitMap.get(u.parentUnitId) : null;
                            const levelStream = [u.academicLevel, u.streamName ? `Stream ${u.streamName}` : null].filter(Boolean).join(" • ");
                            return `
                                <tr>
                                    <td>
                                        <strong>${escapeHtml(u.unitCode)}</strong> — ${escapeHtml(u.unitName)}
                                        ${parent ? `<div style="font-size:0.78rem;color:var(--text-muted);">Parent: ${escapeHtml(parent.unitCode)}</div>` : ""}
                                    </td>
                                    <td><span class="badge badge-info">${escapeHtml(labelOf(UNIT_TYPES, u.unitType))}</span></td>
                                    <td>${escapeHtml(levelStream || "-")}</td>
                                    <td>${u.capacity ?? "-"}</td>
                                    <td>${statusBadge(ACTIVE_INACTIVE_STATUSES, u.status)}</td>
                                    <td>
                                        <div class="academics-row-actions">
                                            <button type="button" class="btn btn-ghost btn-sm aca-edit-unit-btn" data-unit-id="${escapeHtml(u.id)}">✏️ Edit</button>
                                            <button type="button" class="btn btn-primary btn-sm aca-unit-curr-btn" data-unit-id="${escapeHtml(u.id)}">🔗 Subjects</button>
                                        </div>
                                    </td>
                                </tr>
                            `;
                        }).join("")}
                    </tbody>
                </table>
            </div>
        `;

        unitsTableContainer.querySelectorAll(".aca-edit-unit-btn").forEach((btn) => {
            btn.addEventListener("click", () => {
                const unit = state.unitMap.get(btn.dataset.unitId);
                if (unit) openEditUnitForm(unit);
            });
        });

        unitsTableContainer.querySelectorAll(".aca-unit-curr-btn").forEach((btn) => {
            btn.addEventListener("click", async () => {
                const unitId = btn.dataset.unitId;
                activateTab("curriculum");
                currUnitSelect.value = unitId;
                asgUnitSelect.value = unitId;
                await loadUnitSubjects(unitId);
            });
        });
    }

    function renderSubjectsTable() {
        const q = (subjSearch.value || "").trim().toLowerCase();
        const catFilter = subjFilterCat.value;
        const typeFilter = subjFilterType.value;

        const filtered = state.subjects.filter((s) => {
            if (catFilter && s.category !== catFilter) return false;
            if (typeFilter && s.subjectType !== typeFilter) return false;
            if (q) {
                const hay = [s.subjectCode, s.subjectName, s.category, s.subjectType, s.description].filter(Boolean).join(" ").toLowerCase();
                if (!hay.includes(q)) return false;
            }
            return true;
        });

        subjectsCountBadge.textContent = `${filtered.length} ${filtered.length === 1 ? "subject" : "subjects"}`;
        if (filtered.length === 0) {
            subjectsTableContainer.innerHTML = `<div class="empty-state">${state.subjects.length === 0 ? "No subjects configured yet. Create your first subject on the right." : "No subjects match your search or filters."}</div>`;
            return;
        }

        subjectsTableContainer.innerHTML = `
            <div class="table-responsive">
                <table class="data-table">
                    <thead>
                        <tr>
                            <th>Code &amp; Subject</th>
                            <th>Type / Category</th>
                            <th>Marks (Pass / Max)</th>
                            <th>CA / Exam %</th>
                            <th>Load</th>
                            <th>Status</th>
                        </tr>
                    </thead>
                    <tbody>
                        ${filtered.map((s) => {
                            const loadParts = [
                                s.weeklyPeriods != null ? `${s.weeklyPeriods} pds/wk` : null,
                                s.creditUnits != null ? `${s.creditUnits} cr` : null
                            ].filter(Boolean).join(" • ");
                            return `
                                <tr>
                                    <td>
                                        <strong>${escapeHtml(s.subjectCode)}</strong> — ${escapeHtml(s.subjectName)}
                                        ${s.description ? `<div style="font-size:0.78rem;color:var(--text-muted);">${escapeHtml(s.description)}</div>` : ""}
                                    </td>
                                    <td>
                                        ${statusBadge(SUBJECT_CATEGORIES, s.category)}
                                        <div style="font-size:0.78rem;color:var(--text-muted);margin-top:2px;">${escapeHtml(labelOf(SUBJECT_TYPES, s.subjectType))}</div>
                                    </td>
                                    <td>${escapeHtml(String(s.passMark ?? 50))} / ${escapeHtml(String(s.maximumMarks ?? 100))}</td>
                                    <td><strong>${escapeHtml(String(s.caWeightPercentage))}% / ${escapeHtml(String(s.examWeightPercentage))}%</strong></td>
                                    <td>${escapeHtml(loadParts || "-")}</td>
                                    <td>${statusBadge(ACTIVE_INACTIVE_STATUSES, s.status)}</td>
                                </tr>
                            `;
                        }).join("")}
                    </tbody>
                </table>
            </div>
        `;
    }

    function checkDuplicateUnitSubjectGuard() {
        const unitId = asgUnitSelect.value;
        const yearId = asgYearSelect.value;
        const subjectId = asgSubjectSelect.value;
        const missing = !unitId || !yearId || !subjectId;

        if (unitId === currUnitSelect.value) {
            const dup = state.unitSubjects.find((us) => us.subjectId === subjectId && us.academicYearId === yearId);
            if (dup) {
                asgDupWarning.style.display = "block";
                asgDupWarning.textContent = "This subject is already assigned to the selected class for this academic year.";
                asgSubmitBtn.disabled = true;
                return;
            }
        }
        asgDupWarning.style.display = "none";
        asgSubmitBtn.disabled = missing;
    }

    function renderCurriculumTable() {
        const yearFilter = currYearFilter.value;
        const filtered = state.unitSubjects.filter((us) => !yearFilter || us.academicYearId === yearFilter);
        currCountBadge.textContent = `${filtered.length} assigned`;

        if (!currUnitSelect.value) {
            currTableContainer.innerHTML = `<div class="empty-state">Create a class first to assign subjects.</div>`;
            return;
        }
        if (filtered.length === 0) {
            currTableContainer.innerHTML = `<div class="empty-state">No subjects assigned to this class yet for the selected academic year. Use the form on the right to assign subjects.</div>`;
            return;
        }

        currTableContainer.innerHTML = `
            <div class="table-responsive">
                <table class="data-table">
                    <thead>
                        <tr>
                            <th>Subject</th>
                            <th>Category</th>
                            <th>Academic Year</th>
                            <th>Requirement</th>
                            <th>CA / Exam %</th>
                        </tr>
                    </thead>
                    <tbody>
                        ${filtered.map((us) => {
                            const subj = state.subjectMap.get(us.subjectId);
                            return `
                                <tr>
                                    <td><strong>${escapeHtml(subj ? `${subj.subjectCode} — ${subj.subjectName}` : us.subjectId)}</strong></td>
                                    <td>${subj ? statusBadge(SUBJECT_CATEGORIES, subj.category) : "-"}</td>
                                    <td>${escapeHtml(yearName(us.academicYearId))}</td>
                                    <td><span class="badge ${us.required ? "badge-success" : "badge-warning"}">${us.required ? "Compulsory" : "Optional"}</span></td>
                                    <td>${subj ? `${escapeHtml(String(subj.caWeightPercentage))}% / ${escapeHtml(String(subj.examWeightPercentage))}%` : "-"}</td>
                                </tr>
                            `;
                        }).join("")}
                    </tbody>
                </table>
            </div>
        `;
    }

    async function loadUnitSubjects(unitId) {
        if (!unitId) {
            state.unitSubjects = [];
            renderCurriculumTable();
            checkDuplicateUnitSubjectGuard();
            return;
        }
        currTableContainer.innerHTML = `<div class="empty-state">Loading class curriculum...</div>`;
        try {
            const res = await apiRequest(`/academic-units/${encodeURIComponent(unitId)}/subjects`);
            state.unitSubjects = res.data || [];
            renderCurriculumTable();
            checkDuplicateUnitSubjectGuard();
        } catch (err) {
            showBanner("error", `Failed to load assigned subjects: ${err.message}`);
            currTableContainer.innerHTML = `<div class="empty-state">Unable to load assigned subjects.</div>`;
        }
    }

    function renderYearsTable() {
        yearsCountBadge.textContent = `${state.years.length} ${state.years.length === 1 ? "year" : "years"}`;
        if (state.years.length === 0) {
            yearsTableContainer.innerHTML = `<div class="empty-state">No academic years configured yet.</div>`;
            return;
        }
        yearsTableContainer.innerHTML = `
            <div class="table-responsive">
                <table class="data-table">
                    <thead><tr><th>Year</th><th>Date Range</th><th>Status</th></tr></thead>
                    <tbody>
                        ${state.years.map((y) => `
                            <tr>
                                <td><strong>${escapeHtml(y.yearName)}</strong></td>
                                <td>${escapeHtml(y.startDate)} &rarr; ${escapeHtml(y.endDate)}</td>
                                <td>${statusBadge(YEAR_STATUSES, y.status)}</td>
                            </tr>
                        `).join("")}
                    </tbody>
                </table>
            </div>
        `;
    }

    function renderPeriodsTable() {
        const yearFilter = periodFilterYear.value;
        const filtered = state.periods.filter((p) => !yearFilter || p.academicYearId === yearFilter);
        periodsCountBadge.textContent = `${filtered.length} ${filtered.length === 1 ? "period" : "periods"}`;

        if (filtered.length === 0) {
            periodsTableContainer.innerHTML = `<div class="empty-state">No academic terms or semesters configured yet.</div>`;
            return;
        }
        periodsTableContainer.innerHTML = `
            <div class="table-responsive">
                <table class="data-table">
                    <thead><tr><th>Period</th><th>Academic Year</th><th>Date Range</th><th>Status</th></tr></thead>
                    <tbody>
                        ${filtered.map((p) => `
                            <tr>
                                <td>
                                    <strong>${escapeHtml(p.periodName)}</strong>
                                    <div style="font-size:0.78rem;color:var(--text-muted);">${escapeHtml(labelOf(PERIOD_TYPES, p.periodType))}</div>
                                </td>
                                <td>${escapeHtml(yearName(p.academicYearId))}</td>
                                <td>${escapeHtml(p.startDate)} &rarr; ${escapeHtml(p.endDate)}</td>
                                <td>${statusBadge(YEAR_STATUSES, p.status)}</td>
                            </tr>
                        `).join("")}
                    </tbody>
                </table>
            </div>
        `;
    }

    async function bootstrapData() {
        showBanner("", "");
        refreshBtn.disabled = true;
        refreshBtn.textContent = "⏳ Loading...";
        try {
            const [yearsRes, periodsRes, unitsRes, subjectsRes] = await Promise.all([
                apiRequest("/academic-years"),
                apiRequest("/academic-periods"),
                apiRequest("/academic-units"),
                apiRequest("/subjects")
            ]);

            state.years = yearsRes.data || [];
            state.yearMap.clear();
            state.years.forEach((y) => state.yearMap.set(y.id, y));

            state.periods = periodsRes.data || [];

            state.units = unitsRes.data || [];
            state.unitMap.clear();
            state.units.forEach((u) => state.unitMap.set(u.id, u));

            state.subjects = subjectsRes.data || [];
            state.subjectMap.clear();
            state.subjects.forEach((s) => state.subjectMap.set(s.id, s));

            renderKpis();
            populateDropdowns();
            renderUnitsTable();
            renderSubjectsTable();
            renderYearsTable();
            renderPeriodsTable();

            if (currUnitSelect.value) {
                await loadUnitSubjects(currUnitSelect.value);
            } else {
                renderCurriculumTable();
                checkDuplicateUnitSubjectGuard();
            }
        } catch (err) {
            showBanner("error", `Failed to load academic setup data: ${err.message}`);
            unitsTableContainer.innerHTML = `<div class="empty-state">Unable to load academic units.</div>`;
            subjectsTableContainer.innerHTML = `<div class="empty-state">Unable to load subjects.</div>`;
        } finally {
            refreshBtn.disabled = false;
            refreshBtn.textContent = "🔄 Refresh All";
        }
    }

    // Create Academic Unit
    createUnitForm.addEventListener("submit", async (e) => {
        e.preventDefault();
        const raw = Object.fromEntries(new FormData(createUnitForm).entries());
        const unitCode = (raw.unitCode || "").trim();
        const unitName = (raw.unitName || "").trim();
        const capVal = raw.capacity ? Number(raw.capacity) : null;

        if (!unitCode || !unitName) {
            showBanner("error", "Unit Code and Unit Name are required.");
            return;
        }
        if (capVal !== null && (!Number.isInteger(capVal) || capVal < 1)) {
            showBanner("error", "Capacity must be a whole number of at least 1.");
            return;
        }

        createUnitBtn.disabled = true;
        createUnitBtn.textContent = "⏳ Saving...";
        try {
            const res = await apiRequest("/academic-units", {
                method: "POST",
                body: JSON.stringify({
                    parentUnitId: raw.parentUnitId || null,
                    unitCode,
                    unitName,
                    unitType: raw.unitType || "CLASS",
                    academicLevel: (raw.academicLevel || "").trim() || null,
                    streamName: (raw.streamName || "").trim() || null,
                    capacity: capVal,
                    classTeacherUserId: null,
                    description: (raw.description || "").trim() || null
                })
            });
            createUnitForm.reset();
            root.querySelector("#aca-new-unit-cap").value = "45";
            showBanner("success", `Academic unit ${res.data.unitCode} — ${res.data.unitName} created.`);
            showToast(`Created ${res.data.unitCode}!`, "success");
            await bootstrapData();
        } catch (err) {
            showBanner("error", `Failed to create academic unit: ${err.message}`);
            showToast(err.message, "error");
        } finally {
            createUnitBtn.disabled = false;
            createUnitBtn.textContent = "✔ Create Class / Unit";
        }
    });

    // Edit Academic Unit
    closeEditUnitBtn.addEventListener("click", () => { editUnitCard.style.display = "none"; });
    editUnitForm.addEventListener("submit", async (e) => {
        e.preventDefault();
        const raw = Object.fromEntries(new FormData(editUnitForm).entries());
        const unitId = raw.id;
        const unitName = (raw.unitName || "").trim();
        const capVal = raw.capacity ? Number(raw.capacity) : null;
        if (!unitId || !unitName) {
            showBanner("error", "Unit Name cannot be empty.");
            return;
        }
        if (capVal !== null && (!Number.isInteger(capVal) || capVal < 1)) {
            showBanner("error", "Capacity must be a whole number of at least 1.");
            return;
        }

        saveEditUnitBtn.disabled = true;
        saveEditUnitBtn.textContent = "⏳ Updating...";
        try {
            const res = await apiRequest(`/academic-units/${encodeURIComponent(unitId)}`, {
                method: "PATCH",
                body: JSON.stringify({
                    unitName,
                    academicLevel: (raw.academicLevel || "").trim(),
                    streamName: (raw.streamName || "").trim(),
                    capacity: capVal,
                    classTeacherUserId: null,
                    description: (raw.description || "").trim(),
                    status: raw.status || "ACTIVE"
                })
            });
            editUnitCard.style.display = "none";
            showBanner("success", `Updated ${res.data.unitCode} — ${res.data.unitName}.`);
            showToast("Academic unit updated!", "success");
            await bootstrapData();
        } catch (err) {
            showBanner("error", `Failed to update unit: ${err.message}`);
            showToast(err.message, "error");
        } finally {
            saveEditUnitBtn.disabled = false;
            saveEditUnitBtn.textContent = "💾 Save Unit Changes";
        }
    });

    // Create Subject
    createSubjectForm.addEventListener("submit", async (e) => {
        e.preventDefault();
        const raw = Object.fromEntries(new FormData(createSubjectForm).entries());
        const subjectCode = (raw.subjectCode || "").trim();
        const subjectName = (raw.subjectName || "").trim();
        const maxMarks = Number(raw.maximumMarks || 100);
        const passMark = Number(raw.passMark || 50);
        const caWeight = Number(raw.caWeightPercentage);
        const examWeight = Number(raw.examWeightPercentage);
        const weeklyPeriods = raw.weeklyPeriods ? Number(raw.weeklyPeriods) : null;
        const creditUnits = raw.creditUnits !== "" ? Number(raw.creditUnits) : null;

        if (!subjectCode || !subjectName) {
            showBanner("error", "Subject Code and Subject Name are required.");
            return;
        }
        if (passMark > maxMarks) {
            showBanner("error", "Pass Mark cannot exceed Maximum Marks.");
            return;
        }
        if (Math.abs((caWeight + examWeight) - 100) > 0.001) {
            showBanner("error", "CA Weight % + Exam Weight % must total exactly 100%.");
            return;
        }

        createSubjectBtn.disabled = true;
        createSubjectBtn.textContent = "⏳ Saving...";
        try {
            const res = await apiRequest("/subjects", {
                method: "POST",
                body: JSON.stringify({
                    subjectCode,
                    subjectName,
                    subjectType: raw.subjectType || "SUBJECT",
                    category: raw.category || "CORE",
                    creditUnits,
                    weeklyPeriods,
                    maximumMarks: maxMarks,
                    passMark,
                    caWeightPercentage: caWeight,
                    examWeightPercentage: examWeight,
                    description: (raw.description || "").trim() || null
                })
            });
            createSubjectForm.reset();
            root.querySelector("#aca-new-subj-max").value = "100";
            root.querySelector("#aca-new-subj-pass").value = "50";
            root.querySelector("#aca-new-subj-ca").value = "40";
            root.querySelector("#aca-new-subj-exam").value = "60";
            showBanner("success", `Subject ${res.data.subjectCode} — ${res.data.subjectName} saved.`);
            showToast(`Created ${res.data.subjectCode}!`, "success");
            await bootstrapData();
        } catch (err) {
            showBanner("error", `Failed to create subject: ${err.message}`);
            showToast(err.message, "error");
        } finally {
            createSubjectBtn.disabled = false;
            createSubjectBtn.textContent = "✔ Save Subject";
        }
    });

    // Assign Subject to Unit
    currUnitSelect.addEventListener("change", () => {
        asgUnitSelect.value = currUnitSelect.value;
        loadUnitSubjects(currUnitSelect.value);
    });
    currYearFilter.addEventListener("change", () => renderCurriculumTable());
    asgUnitSelect.addEventListener("change", () => {
        if (asgUnitSelect.value !== currUnitSelect.value) {
            currUnitSelect.value = asgUnitSelect.value;
            loadUnitSubjects(asgUnitSelect.value);
        } else {
            checkDuplicateUnitSubjectGuard();
        }
    });
    asgYearSelect.addEventListener("change", () => checkDuplicateUnitSubjectGuard());
    asgSubjectSelect.addEventListener("change", () => checkDuplicateUnitSubjectGuard());

    assignSubjForm.addEventListener("submit", async (e) => {
        e.preventDefault();
        const unitId = asgUnitSelect.value;
        const academicYearId = asgYearSelect.value;
        const subjectId = asgSubjectSelect.value;
        if (!unitId || !academicYearId || !subjectId) {
            showBanner("error", "Class, Academic Year, and Subject are required.");
            return;
        }

        asgSubmitBtn.disabled = true;
        asgSubmitBtn.textContent = "⏳ Assigning...";
        try {
            await apiRequest(`/academic-units/${encodeURIComponent(unitId)}/subjects`, {
                method: "POST",
                body: JSON.stringify({
                    subjectId,
                    academicYearId,
                    required: Boolean(asgRequiredCheck.checked)
                })
            });
            showBanner("success", "Subject assigned to class curriculum successfully.");
            showToast("Subject assigned to class!", "success");
            currUnitSelect.value = unitId;
            await loadUnitSubjects(unitId);
        } catch (err) {
            showBanner("error", `Failed to assign subject: ${err.message}`);
            showToast(err.message, "error");
        } finally {
            asgSubmitBtn.disabled = false;
            asgSubmitBtn.textContent = "🔗 Assign Subject";
            checkDuplicateUnitSubjectGuard();
        }
    });

    // Create Academic Year
    createYearForm.addEventListener("submit", async (e) => {
        e.preventDefault();
        const raw = Object.fromEntries(new FormData(createYearForm).entries());
        const yearNameVal = (raw.yearName || "").trim();
        if (!yearNameVal || !raw.startDate || !raw.endDate) {
            showBanner("error", "Year Name, Start Date, and End Date are required.");
            return;
        }
        if (raw.endDate <= raw.startDate) {
            showBanner("error", "End Date must be after Start Date.");
            return;
        }

        createYearBtn.disabled = true;
        createYearBtn.textContent = "⏳ Creating...";
        try {
            const res = await apiRequest("/academic-years", {
                method: "POST",
                body: JSON.stringify({
                    yearName: yearNameVal,
                    startDate: raw.startDate,
                    endDate: raw.endDate,
                    status: raw.status || "PLANNED"
                })
            });
            createYearForm.reset();
            showBanner("success", `Academic year "${res.data.yearName}" created.`);
            showToast(`Academic year ${res.data.yearName} created!`, "success");
            await bootstrapData();
        } catch (err) {
            showBanner("error", `Failed to create academic year: ${err.message}`);
            showToast(err.message, "error");
        } finally {
            createYearBtn.disabled = false;
            createYearBtn.textContent = "➕ Create Academic Year";
        }
    });

    // Create Academic Period
    createPeriodForm.addEventListener("submit", async (e) => {
        e.preventDefault();
        const raw = Object.fromEntries(new FormData(createPeriodForm).entries());
        const periodNameVal = (raw.periodName || "").trim();
        if (!raw.academicYearId || !periodNameVal || !raw.startDate || !raw.endDate) {
            showBanner("error", "Academic Year, Period Name, Start Date, and End Date are required.");
            return;
        }
        if (raw.endDate <= raw.startDate) {
            showBanner("error", "Period End Date must be after Start Date.");
            return;
        }

        createPeriodBtn.disabled = true;
        createPeriodBtn.textContent = "⏳ Creating...";
        try {
            const res = await apiRequest("/academic-periods", {
                method: "POST",
                body: JSON.stringify({
                    academicYearId: raw.academicYearId,
                    periodName: periodNameVal,
                    periodType: raw.periodType || "TERM",
                    startDate: raw.startDate,
                    endDate: raw.endDate,
                    status: raw.status || "PLANNED"
                })
            });
            createPeriodForm.reset();
            showBanner("success", `Academic period "${res.data.periodName}" created.`);
            showToast(`Created ${res.data.periodName}!`, "success");
            await bootstrapData();
        } catch (err) {
            showBanner("error", `Failed to create academic period: ${err.message}`);
            showToast(err.message, "error");
        } finally {
            createPeriodBtn.disabled = false;
            createPeriodBtn.textContent = "➕ Create Term / Period";
        }
    });

    // Tabs & Filters
    root.querySelectorAll("[data-aca-tab]").forEach((btn) => {
        btn.addEventListener("click", () => activateTab(btn.dataset.acaTab));
    });
    unitSearch.addEventListener("input", () => renderUnitsTable());
    unitFilterType.addEventListener("change", () => renderUnitsTable());
    unitFilterStatus.addEventListener("change", () => renderUnitsTable());
    subjSearch.addEventListener("input", () => renderSubjectsTable());
    subjFilterCat.addEventListener("change", () => renderSubjectsTable());
    subjFilterType.addEventListener("change", () => renderSubjectsTable());
    periodFilterYear.addEventListener("change", () => renderPeriodsTable());
    refreshBtn.addEventListener("click", () => bootstrapData());

    bootstrapData();
}
