import { apiRequest } from "../core/apiClient.js";
import { authStore } from "../core/authStore.js";
import { escapeHtml } from "../components/modal.js";
import { showToast } from "../components/toast.js";
import { mountPortalAccountPanel } from "../components/portalAccountPanel.js";
import {
    MAX_AVATAR_BYTES,
    fetchAuthorizedBlobUrl,
    formatFileSize,
    getInitials,
    validatePhotoFile
} from "../core/mediaHelper.js";

/**
 * Exact backend Teacher.EmploymentStatus enum values (Teacher.java).
 */
const EMPLOYMENT_STATUSES = [
    { value: "ACTIVE", label: "Active", badge: "badge-success" },
    { value: "ON_LEAVE", label: "On Leave", badge: "badge-warning" },
    { value: "INACTIVE", label: "Inactive", badge: "badge-danger" },
    { value: "RESIGNED", label: "Resigned", badge: "badge-danger" }
];

/**
 * Exact backend Teacher.EmploymentType enum values (Teacher.java).
 */
const EMPLOYMENT_TYPES = [
    { value: "FULL_TIME", label: "Full-Time", badge: "badge-info" },
    { value: "PART_TIME", label: "Part-Time", badge: "badge-warning" },
    { value: "CONTRACT", label: "Contract", badge: "badge-warning" },
    { value: "NON_TEACHING", label: "Non-Teaching", badge: "badge-info" }
];

/**
 * Exact backend TeachingAssignment.Status enum values (TeachingAssignment.java).
 */
const ASSIGNMENT_STATUS_BADGES = {
    ACTIVE: { label: "Active", badge: "badge-success" },
    COMPLETED: { label: "Completed", badge: "badge-info" }
};

function todayIsoDate() {
    const now = new Date();
    const y = now.getFullYear();
    const m = String(now.getMonth() + 1).padStart(2, "0");
    const d = String(now.getDate()).padStart(2, "0");
    return `${y}-${m}-${d}`;
}

function fullName(teacher) {
    return [teacher.firstName, teacher.lastName].filter(Boolean).join(" ");
}

function formatUnitLabel(unit) {
    if (!unit) return "Unknown Class";
    const stream = unit.streamName ? ` (${unit.streamName})` : "";
    return `${unit.unitCode} — ${unit.unitName}${stream}`;
}

function formatSubjectLabel(subject) {
    if (!subject) return "Unknown Subject";
    return `${subject.subjectCode} — ${subject.subjectName}`;
}

function statusBadge(status) {
    const meta = EMPLOYMENT_STATUSES.find((s) => s.value === status) || { label: status || "Unknown", badge: "badge-info" };
    return `<span class="badge ${meta.badge}">${escapeHtml(meta.label)}</span>`;
}

function employmentTypeBadge(type) {
    const meta = EMPLOYMENT_TYPES.find((t) => t.value === type) || { label: type || "-", badge: "badge-info" };
    return `<span class="badge ${meta.badge}">${escapeHtml(meta.label)}</span>`;
}

function assignmentStatusBadge(status) {
    const meta = ASSIGNMENT_STATUS_BADGES[status] || { label: status || "Unknown", badge: "badge-info" };
    return `<span class="badge ${meta.badge}">${escapeHtml(meta.label)}</span>`;
}

function isValidEmailOrEmpty(val) {
    if (!val) return true;
    return /^[^\s@]+@[^\s@]+\.[^\s@]+$/.test(val);
}

/**
 * Interactive School Admin Teachers & Teaching Assignments Module.
 * Uses ONLY verified existing Spring Boot REST endpoints under /api/v1:
 *  - GET    /api/v1/teachers?status=&department=&search=&page=&size=
 *  - POST   /api/v1/teachers
 *  - GET    /api/v1/teachers/{id}
 *  - PATCH  /api/v1/teachers/{id}
 *  - PATCH  /api/v1/teachers/{id}/status
 *  - GET    /api/v1/teaching-assignments
 *  - GET    /api/v1/teachers/{id}/assignments
 *  - POST   /api/v1/teaching-assignments
 *  - DELETE /api/v1/teaching-assignments/{id}
 *  - GET    /api/v1/academic-years
 *  - GET    /api/v1/academic-periods
 *  - GET    /api/v1/academic-units
 *  - GET    /api/v1/subjects
 */
export async function renderTeachersView() {
    const user = authStore.getUser();
    const schoolName = user?.institution?.name || "Your School";

    if (authStore.isDemoMode() || !authStore.getAccessToken()) {
        return {
            html: `
                <section class="hero-banner">
                    <div>
                        <h2>Teacher Management — ${escapeHtml(schoolName)}</h2>
                        <p>Register teaching staff, manage profiles &amp; employment status, and assign classes and subjects.</p>
                    </div>
                </section>
                <div class="glass-card">
                    <div class="card-header"><h3>Live Backend Login Required</h3></div>
                    <div class="card-body">
                        <div class="teachers-alert warning" role="alert">
                            Sign in with a live School Admin account connected to the Spring Boot backend to manage teaching staff and class/subject assignments for your school.
                        </div>
                    </div>
                </div>
            `
        };
    }

    const today = todayIsoDate();

    return {
        html: `
            <section class="hero-banner">
                <div>
                    <h2>Teacher Management</h2>
                    <p>Manage staff directory, profiles, employment status, and class/subject teaching assignments for ${escapeHtml(schoolName)} (strictly isolated to your school).</p>
                </div>
                <button type="button" class="btn btn-ghost" id="tch-refresh-btn">🔄 Refresh All</button>
            </section>

            <section class="kpi-grid" aria-live="polite">
                <div class="kpi-card blue"><div class="kpi-icon">👨‍🏫</div><div><div class="kpi-value" id="tch-kpi-total">0</div><div class="kpi-label">Total Staff</div></div></div>
                <div class="kpi-card green"><div class="kpi-icon">✅</div><div><div class="kpi-value" id="tch-kpi-active">0</div><div class="kpi-label">Active Teachers</div></div></div>
                <div class="kpi-card purple"><div class="kpi-icon">📚</div><div><div class="kpi-value" id="tch-kpi-assignments">0</div><div class="kpi-label">Active Teaching Loads</div></div></div>
                <div class="kpi-card orange"><div class="kpi-icon">📋</div><div><div class="kpi-value" id="tch-kpi-other">0</div><div class="kpi-label">On Leave / Inactive / Resigned</div></div></div>
            </section>

            <div id="tch-banner-area"></div>

            <div class="teachers-tabs" role="tablist" aria-label="Teacher Management Sections">
                <button type="button" class="teachers-tab active" data-tch-tab="directory" role="tab" aria-selected="true">👨‍🏫 Teacher Directory</button>
                <button type="button" class="teachers-tab" data-tch-tab="register" role="tab" aria-selected="false">➕ Register Teacher</button>
                <button type="button" class="teachers-tab" data-tch-tab="profile" role="tab" aria-selected="false">👤 Profile, Status &amp; Assignments</button>
            </div>

            <!-- TAB 1: Teacher Directory & Search/Filters -->
            <div class="teachers-panel" data-tch-panel="directory">
                <div class="glass-card">
                    <div class="card-header">
                        <h3>👨‍🏫 Teaching &amp; Support Staff</h3>
                        <span class="badge badge-info" id="tch-dir-count-badge">0 teachers</span>
                    </div>
                    <div class="card-body">
                        <div class="teachers-filter-grid">
                            <div class="form-group" style="margin-bottom:0;">
                                <label class="form-label" for="tch-search-input">Search Name or Staff ID</label>
                                <input class="form-control" id="tch-search-input" placeholder="e.g. KSA-TEA-001 or Sarah...">
                            </div>
                            <div class="form-group" style="margin-bottom:0;">
                                <label class="form-label" for="tch-filter-status">Employment Status</label>
                                <select class="form-control" id="tch-filter-status">
                                    <option value="">All Statuses</option>
                                    ${EMPLOYMENT_STATUSES.map((s) => `<option value="${s.value}">${escapeHtml(s.label)}</option>`).join("")}
                                </select>
                            </div>
                            <div class="form-group" style="margin-bottom:0;">
                                <label class="form-label" for="tch-filter-dept">Department</label>
                                <select class="form-control" id="tch-filter-dept">
                                    <option value="">All Departments</option>
                                </select>
                            </div>
                            <div class="form-group" style="margin-bottom:0;">
                                <label class="form-label" for="tch-filter-type">Employment Type</label>
                                <select class="form-control" id="tch-filter-type">
                                    <option value="">All Types</option>
                                    ${EMPLOYMENT_TYPES.map((t) => `<option value="${t.value}">${escapeHtml(t.label)}</option>`).join("")}
                                </select>
                            </div>
                        </div>

                        <div class="teachers-toolbar" style="margin-top:12px;">
                            <div style="font-size:0.84rem;color:var(--text-muted);" id="tch-page-summary">Loading teachers...</div>
                            <div class="teachers-row-actions">
                                <select class="form-control" id="tch-page-size" aria-label="Rows per page" style="width:auto;min-height:34px;padding:4px 10px;font-size:0.84rem;">
                                    <option value="20">20 / page</option>
                                    <option value="50" selected>50 / page</option>
                                    <option value="100">100 / page</option>
                                </select>
                                <button type="button" class="btn btn-ghost btn-sm" id="tch-clear-filters-btn">✖ Clear Filters</button>
                                <button type="button" class="btn btn-primary btn-sm" id="tch-goto-register-btn">➕ Register New Teacher</button>
                            </div>
                        </div>

                        <div id="tch-directory-table-container">
                            <div class="empty-state">Loading teacher directory from live server...</div>
                        </div>

                        <div class="teachers-pagination" id="tch-pagination-bar" style="display:none;">
                            <button type="button" class="btn btn-ghost btn-sm" id="tch-prev-page-btn">← Previous</button>
                            <span id="tch-page-indicator" style="font-size:0.86rem;font-weight:600;color:var(--royal-blue-900);">Page 1 of 1</span>
                            <button type="button" class="btn btn-ghost btn-sm" id="tch-next-page-btn">Next →</button>
                        </div>
                    </div>
                </div>
            </div>

            <!-- TAB 2: Register New Teacher -->
            <div class="teachers-panel" data-tch-panel="register" style="display:none;">
                <div class="glass-card">
                    <div class="card-header"><h3>➕ Register New Teacher</h3></div>
                    <div class="card-body">
                        <form id="tch-create-form" novalidate>
                            <div class="teachers-section-label">Identity Details</div>
                            <div class="form-grid">
                                <div class="form-group">
                                    <label class="form-label" for="tch-new-first">First Name <span class="req">*</span></label>
                                    <input class="form-control" id="tch-new-first" name="firstName" maxlength="100" required placeholder="e.g. Samuel">
                                </div>
                                <div class="form-group">
                                    <label class="form-label" for="tch-new-last">Last Name <span class="req">*</span></label>
                                    <input class="form-control" id="tch-new-last" name="lastName" maxlength="100" required placeholder="e.g. Okello">
                                </div>
                                <div class="form-group">
                                    <label class="form-label" for="tch-new-staffno">Staff Number (Auto-generated if blank)</label>
                                    <input class="form-control" id="tch-new-staffno" name="staffNumber" maxlength="80" placeholder="Leave blank for auto-ID">
                                </div>
                                <div class="form-group">
                                    <label class="form-label" for="tch-new-gender">Gender</label>
                                    <select class="form-control" id="tch-new-gender" name="gender">
                                        <option value="">Select gender...</option>
                                        <option value="Female">Female</option>
                                        <option value="Male">Male</option>
                                    </select>
                                </div>
                                <div class="form-group">
                                    <label class="form-label" for="tch-new-dob">Date of Birth</label>
                                    <input class="form-control" type="date" id="tch-new-dob" name="dateOfBirth">
                                </div>
                                <div class="form-group">
                                    <label class="form-label" for="tch-new-email">Email</label>
                                    <input class="form-control" type="email" id="tch-new-email" name="email" placeholder="teacher@school.ug">
                                </div>
                                <div class="form-group">
                                    <label class="form-label" for="tch-new-phone">Phone Number</label>
                                    <input class="form-control" id="tch-new-phone" name="phoneNumber" maxlength="30" placeholder="+256 7...">
                                </div>
                            </div>

                            <div class="teachers-section-label">Employment Details</div>
                            <div class="form-grid">
                                <div class="form-group">
                                    <label class="form-label" for="tch-new-dept">Department</label>
                                    <input class="form-control" id="tch-new-dept" name="department" maxlength="120" placeholder="e.g. Mathematics &amp; Sciences">
                                </div>
                                <div class="form-group">
                                    <label class="form-label" for="tch-new-qual">Qualification</label>
                                    <input class="form-control" id="tch-new-qual" name="qualification" maxlength="150" placeholder="e.g. B.Sc. Education">
                                </div>
                                <div class="form-group">
                                    <label class="form-label" for="tch-new-spec">Specialization</label>
                                    <input class="form-control" id="tch-new-spec" name="specialization" maxlength="150" placeholder="e.g. Pure Mathematics">
                                </div>
                                <div class="form-group">
                                    <label class="form-label" for="tch-new-exp">Years of Experience</label>
                                    <input class="form-control" type="number" id="tch-new-exp" name="experienceYears" min="0" step="1" value="0">
                                </div>
                                <div class="form-group">
                                    <label class="form-label" for="tch-new-type">Employment Type</label>
                                    <select class="form-control" id="tch-new-type" name="employmentType">
                                        ${EMPLOYMENT_TYPES.map((t) => `<option value="${t.value}">${escapeHtml(t.label)}</option>`).join("")}
                                    </select>
                                </div>
                                <div class="form-group">
                                    <label class="form-label" for="tch-new-joined">Date Joined</label>
                                    <input class="form-control" type="date" id="tch-new-joined" name="joinedAt" value="${today}">
                                </div>
                            </div>

                            <div class="teachers-section-label">Personal &amp; Emergency Contact</div>
                            <div class="form-grid">
                                <div class="form-group">
                                    <label class="form-label" for="tch-new-address">Residential Address</label>
                                    <input class="form-control" id="tch-new-address" name="address" placeholder="e.g. Bukoto, Kampala">
                                </div>
                                <div class="form-group">
                                    <label class="form-label" for="tch-new-hometown">Home Town</label>
                                    <input class="form-control" id="tch-new-hometown" name="homeTown" maxlength="100" placeholder="e.g. Jinja">
                                </div>
                                <div class="form-group">
                                    <label class="form-label" for="tch-new-nat">Nationality</label>
                                    <input class="form-control" id="tch-new-nat" name="nationality" maxlength="80" value="Ugandan">
                                </div>
                                <div class="form-group">
                                    <label class="form-label" for="tch-new-nok-name">Next of Kin Name</label>
                                    <input class="form-control" id="tch-new-nok-name" name="nextOfKinName" maxlength="150" placeholder="Emergency contact name">
                                </div>
                                <div class="form-group">
                                    <label class="form-label" for="tch-new-nok-phone">Next of Kin Phone</label>
                                    <input class="form-control" id="tch-new-nok-phone" name="nextOfKinPhone" maxlength="30" placeholder="+256 7...">
                                </div>
                                <div class="form-group full-width">
                                    <label class="form-label" for="tch-new-bio">Short Biography</label>
                                    <textarea class="form-control" id="tch-new-bio" name="bio" rows="2" placeholder="Optional teaching background or responsibilities"></textarea>
                                </div>
                            </div>

                            <div class="form-actions">
                                <button type="submit" class="btn btn-success" id="tch-create-submit-btn">✔ Register Teacher</button>
                                <button type="reset" class="btn btn-ghost">Reset Form</button>
                            </div>
                        </form>
                    </div>
                </div>
            </div>

            <!-- TAB 3: Profile, Edit, Status & Class/Subject Assignments -->
            <div class="teachers-panel" data-tch-panel="profile" style="display:none;">
                <div class="glass-card" style="margin-bottom:18px;">
                    <div class="card-header">
                        <h3>👤 Select Teacher to Manage</h3>
                        <span class="badge badge-info" id="tch-selected-staff-badge">No teacher selected</span>
                    </div>
                    <div class="card-body">
                        <div class="teachers-toolbar" style="margin-bottom:0;">
                            <select class="form-control" id="tch-profile-selector" style="max-width:420px;">
                                <option value="">Choose a teacher...</option>
                            </select>
                            <button type="button" class="btn btn-ghost btn-sm" id="tch-back-to-dir-btn">← Back to Directory</button>
                        </div>
                    </div>
                </div>

                <div id="tch-profile-empty" class="glass-card">
                    <div class="card-body">
                        <div class="empty-state">Select a teacher from the Directory or dropdown above to view their profile, edit details, update employment status, or manage class &amp; subject teaching assignments.</div>
                    </div>
                </div>

                <div id="tch-profile-content" style="display:none;">
                    <div class="grid-2" style="margin-bottom:18px;">
                        <div class="glass-card">
                            <div class="card-header">
                                <h3>📄 Teacher Profile Summary</h3>
                                <div id="tch-profile-status-badge"></div>
                            </div>
                            <div class="card-body" id="tch-profile-details-body"></div>
                        </div>

                        <div class="glass-card">
                            <div class="card-header"><h3>🔁 Employment Status</h3></div>
                            <div class="card-body">
                                <form id="tch-status-form" novalidate>
                                    <div class="form-group">
                                        <label class="form-label" for="tch-status-select">Employment Status <span class="req">*</span></label>
                                        <select class="form-control" id="tch-status-select" name="status" required>
                                            ${EMPLOYMENT_STATUSES.map((s) => `<option value="${s.value}">${escapeHtml(s.label)}</option>`).join("")}
                                        </select>
                                    </div>
                                    <div class="teachers-info-note">
                                        Supported backend statuses: <strong>Active</strong>, <strong>On Leave</strong>, <strong>Inactive</strong>, and <strong>Resigned</strong>.
                                    </div>
                                    <button type="submit" class="btn btn-primary btn-block" id="tch-status-submit-btn">💾 Update Status</button>
                                </form>
                            </div>
                        </div>
                    </div>

                    <div id="tch-portal-account-card" style="margin-bottom:18px;"></div>

                    <div class="grid-2" style="margin-bottom:18px;">
                        <div class="glass-card">
                            <div class="card-header"><h3>✏️ Edit Teacher Profile</h3></div>
                            <div class="card-body">
                                <form id="tch-edit-form" novalidate>
                                    <div class="form-grid">
                                        <div class="form-group">
                                            <label class="form-label" for="tch-edit-first">First Name <span class="req">*</span></label>
                                            <input class="form-control" id="tch-edit-first" name="firstName" maxlength="100" required>
                                        </div>
                                        <div class="form-group">
                                            <label class="form-label" for="tch-edit-last">Last Name <span class="req">*</span></label>
                                            <input class="form-control" id="tch-edit-last" name="lastName" maxlength="100" required>
                                        </div>
                                        <div class="form-group">
                                            <label class="form-label" for="tch-edit-email">Email</label>
                                            <input class="form-control" type="email" id="tch-edit-email" name="email">
                                        </div>
                                        <div class="form-group">
                                            <label class="form-label" for="tch-edit-phone">Phone Number</label>
                                            <input class="form-control" id="tch-edit-phone" name="phoneNumber" maxlength="30">
                                        </div>
                                        <div class="form-group">
                                            <label class="form-label" for="tch-edit-dept">Department</label>
                                            <input class="form-control" id="tch-edit-dept" name="department" maxlength="120">
                                        </div>
                                        <div class="form-group">
                                            <label class="form-label" for="tch-edit-qual">Qualification</label>
                                            <input class="form-control" id="tch-edit-qual" name="qualification" maxlength="150">
                                        </div>
                                        <div class="form-group">
                                            <label class="form-label" for="tch-edit-spec">Specialization</label>
                                            <input class="form-control" id="tch-edit-spec" name="specialization" maxlength="150">
                                        </div>
                                        <div class="form-group">
                                            <label class="form-label" for="tch-edit-exp">Experience (Years)</label>
                                            <input class="form-control" type="number" id="tch-edit-exp" name="experienceYears" min="0" step="1">
                                        </div>
                                        <div class="form-group">
                                            <label class="form-label" for="tch-edit-type">Employment Type</label>
                                            <select class="form-control" id="tch-edit-type" name="employmentType">
                                                ${EMPLOYMENT_TYPES.map((t) => `<option value="${t.value}">${escapeHtml(t.label)}</option>`).join("")}
                                            </select>
                                        </div>
                                        <div class="form-group">
                                            <label class="form-label" for="tch-edit-address">Address</label>
                                            <input class="form-control" id="tch-edit-address" name="address">
                                        </div>
                                        <div class="form-group full-width">
                                            <label class="form-label" for="tch-edit-bio">Biography</label>
                                            <textarea class="form-control" id="tch-edit-bio" name="bio" rows="2"></textarea>
                                        </div>
                                    </div>
                                    <div class="teachers-info-note">
                                        Note: Gender, Date of Birth, Home Town, Nationality, Next of Kin, and Date Joined are captured at registration and are read-only in <code>PATCH /api/v1/teachers/{id}</code>.
                                    </div>
                                    <button type="submit" class="btn btn-success btn-block" id="tch-edit-submit-btn">💾 Save Profile Changes</button>
                                </form>
                            </div>
                        </div>

                        <div class="glass-card">
                            <div class="card-header"><h3>📚 Assign Class &amp; Subject</h3></div>
                            <div class="card-body">
                                <form id="tch-assign-form" novalidate>
                                    <div class="form-group">
                                        <label class="form-label" for="tch-assign-year">Academic Year <span class="req">*</span></label>
                                        <select class="form-control" id="tch-assign-year" name="academicYearId" required>
                                            <option value="">Select academic year...</option>
                                        </select>
                                    </div>
                                    <div class="form-group">
                                        <label class="form-label" for="tch-assign-period">Academic Period / Term (Optional)</label>
                                        <select class="form-control" id="tch-assign-period" name="academicPeriodId">
                                            <option value="">All terms in year</option>
                                        </select>
                                    </div>
                                    <div class="form-group">
                                        <label class="form-label" for="tch-assign-unit">Class / Academic Unit <span class="req">*</span></label>
                                        <select class="form-control" id="tch-assign-unit" name="academicUnitId" required>
                                            <option value="">Select class...</option>
                                        </select>
                                    </div>
                                    <div class="form-group">
                                        <label class="form-label" for="tch-assign-subject">Subject <span class="req">*</span></label>
                                        <select class="form-control" id="tch-assign-subject" name="subjectId" required>
                                            <option value="">Select subject...</option>
                                        </select>
                                    </div>
                                    <div id="tch-assign-dup-warning" class="teachers-alert warning" style="display:none;margin-bottom:12px;"></div>
                                    <button type="submit" class="btn btn-primary btn-block" id="tch-assign-submit-btn">➕ Assign Teaching Load</button>
                                </form>
                            </div>
                        </div>
                    </div>

                    <div class="glass-card">
                        <div class="card-header">
                            <h3>🗂️ Class &amp; Subject Teaching Assignments</h3>
                            <span class="badge badge-info" id="tch-assign-history-badge">0 assignments</span>
                        </div>
                        <div class="card-body">
                            <div id="tch-assign-history-container">
                                <div class="empty-state">Loading teaching assignments...</div>
                            </div>
                        </div>
                    </div>
                </div>
            </div>
        `,
        bind: (root) => bindTeachersView(root)
    };
}

function bindTeachersView(root) {
    const state = {
        teachers: [],
        teacherMap: new Map(),
        knownDepartments: new Set(),
        activeAssignmentsAll: [],
        activeCountByTeacher: new Map(),
        years: [],
        yearMap: new Map(),
        periods: [],
        periodMap: new Map(),
        units: [],
        unitMap: new Map(),
        subjects: [],
        subjectMap: new Map(),
        page: 0,
        size: 50,
        totalElements: 0,
        totalPages: 1,
        selectedTeacherId: null,
        selectedTeacher: null,
        selectedAssignments: [],
        activeTab: "directory",
        loading: false,
        error: null,
        searchTimer: null
    };

    const bannerArea = root.querySelector("#tch-banner-area");
    const refreshBtn = root.querySelector("#tch-refresh-btn");

    // KPIs
    const kpiTotal = root.querySelector("#tch-kpi-total");
    const kpiActive = root.querySelector("#tch-kpi-active");
    const kpiAssignments = root.querySelector("#tch-kpi-assignments");
    const kpiOther = root.querySelector("#tch-kpi-other");

    // Directory controls
    const dirCountBadge = root.querySelector("#tch-dir-count-badge");
    const searchInput = root.querySelector("#tch-search-input");
    const filterStatus = root.querySelector("#tch-filter-status");
    const filterDept = root.querySelector("#tch-filter-dept");
    const filterType = root.querySelector("#tch-filter-type");
    const pageSizeSelect = root.querySelector("#tch-page-size");
    const pageSummary = root.querySelector("#tch-page-summary");
    const clearFiltersBtn = root.querySelector("#tch-clear-filters-btn");
    const gotoRegisterBtn = root.querySelector("#tch-goto-register-btn");
    const directoryTableContainer = root.querySelector("#tch-directory-table-container");
    const paginationBar = root.querySelector("#tch-pagination-bar");
    const prevPageBtn = root.querySelector("#tch-prev-page-btn");
    const nextPageBtn = root.querySelector("#tch-next-page-btn");
    const pageIndicator = root.querySelector("#tch-page-indicator");

    // Create form
    const createForm = root.querySelector("#tch-create-form");
    const createSubmitBtn = root.querySelector("#tch-create-submit-btn");

    // Profile tab
    const profileSelector = root.querySelector("#tch-profile-selector");
    const selectedStaffBadge = root.querySelector("#tch-selected-staff-badge");
    const backToDirBtn = root.querySelector("#tch-back-to-dir-btn");
    const profileEmpty = root.querySelector("#tch-profile-empty");
    const profileContent = root.querySelector("#tch-profile-content");
    const profileStatusBadge = root.querySelector("#tch-profile-status-badge");
    const profileDetailsBody = root.querySelector("#tch-profile-details-body");

    // Status form
    const statusForm = root.querySelector("#tch-status-form");
    const statusSelect = root.querySelector("#tch-status-select");
    const statusSubmitBtn = root.querySelector("#tch-status-submit-btn");

    // Edit form
    const editForm = root.querySelector("#tch-edit-form");
    const editSubmitBtn = root.querySelector("#tch-edit-submit-btn");

    // Assignment form & table
    const assignForm = root.querySelector("#tch-assign-form");
    const assignYearSelect = root.querySelector("#tch-assign-year");
    const assignPeriodSelect = root.querySelector("#tch-assign-period");
    const assignUnitSelect = root.querySelector("#tch-assign-unit");
    const assignSubjectSelect = root.querySelector("#tch-assign-subject");
    const assignDupWarning = root.querySelector("#tch-assign-dup-warning");
    const assignSubmitBtn = root.querySelector("#tch-assign-submit-btn");
    const assignHistoryBadge = root.querySelector("#tch-assign-history-badge");
    const assignHistoryContainer = root.querySelector("#tch-assign-history-container");

    function showBanner(type, message) {
        state.error = type === "error" ? message : null;
        if (!message) {
            bannerArea.innerHTML = "";
            return;
        }
        bannerArea.innerHTML = `<div class="teachers-alert ${type}" role="alert">${escapeHtml(message)}</div>`;
    }

    function activateTab(tabName) {
        state.activeTab = tabName;
        root.querySelectorAll("[data-tch-tab]").forEach((btn) => {
            const active = btn.dataset.tchTab === tabName;
            btn.classList.toggle("active", active);
            btn.setAttribute("aria-selected", active ? "true" : "false");
        });
        root.querySelectorAll("[data-tch-panel]").forEach((panel) => {
            panel.style.display = panel.dataset.tchPanel === tabName ? "" : "none";
        });
    }

    function yearLabel(yearId) {
        const y = state.yearMap.get(yearId);
        return y ? `${y.yearName} (${y.status})` : `Year (${String(yearId || "").slice(0, 8)}...)`;
    }

    function periodLabel(periodId) {
        if (!periodId) return "Full Year";
        const p = state.periodMap.get(periodId);
        return p ? p.periodName : `Period (${String(periodId).slice(0, 8)}...)`;
    }

    function unitLabel(unitId) {
        const u = state.unitMap.get(unitId);
        return u ? formatUnitLabel(u) : `Class (${String(unitId || "").slice(0, 8)}...)`;
    }

    function subjectLabel(subjectId) {
        const s = state.subjectMap.get(subjectId);
        return s ? formatSubjectLabel(s) : `Subject (${String(subjectId || "").slice(0, 8)}...)`;
    }

    function syncAssignPeriodDropdown() {
        const selectedYearId = assignYearSelect.value;
        const matchingPeriods = state.periods.filter((p) => !selectedYearId || p.academicYearId === selectedYearId);
        assignPeriodSelect.innerHTML = `<option value="">All terms in year</option>` + matchingPeriods.map((p) => `
            <option value="${escapeHtml(p.id)}">${escapeHtml(p.periodName)} (${escapeHtml(p.status)})</option>
        `).join("");
    }

    function populateReferenceDropdowns() {
        assignYearSelect.innerHTML = state.years.length === 0
            ? `<option value="">No academic years configured</option>`
            : state.years.map((y) => `<option value="${escapeHtml(y.id)}">${escapeHtml(y.yearName)} (${escapeHtml(y.status)})</option>`).join("");

        const activeYear = state.years.find((y) => y.status === "ACTIVE") || state.years[0];
        if (activeYear) assignYearSelect.value = activeYear.id;
        syncAssignPeriodDropdown();

        assignUnitSelect.innerHTML = state.units.length === 0
            ? `<option value="">No classes configured</option>`
            : state.units.map((u) => `<option value="${escapeHtml(u.id)}">${escapeHtml(formatUnitLabel(u))}</option>`).join("");

        assignSubjectSelect.innerHTML = state.subjects.length === 0
            ? `<option value="">No subjects configured</option>`
            : state.subjects.map((s) => `<option value="${escapeHtml(s.id)}">${escapeHtml(formatSubjectLabel(s))}</option>`).join("");
    }

    function renderSummaryCards() {
        const activeCount = state.teachers.filter((t) => t.employmentStatus === "ACTIVE").length;
        const otherCount = state.teachers.length - activeCount;
        kpiTotal.textContent = String(state.totalElements || state.teachers.length);
        kpiActive.textContent = String(activeCount);
        kpiAssignments.textContent = String(state.activeAssignmentsAll.length);
        kpiOther.textContent = String(otherCount);
    }

    function renderDepartmentOptions() {
        state.teachers.forEach((t) => {
            const dept = (t.department || "").trim();
            if (dept) state.knownDepartments.add(dept);
        });
        const prev = filterDept.value;
        const depts = Array.from(state.knownDepartments).sort((a, b) => a.localeCompare(b));
        filterDept.innerHTML = `<option value="">All Departments</option>` + depts.map((d) => `
            <option value="${escapeHtml(d)}">${escapeHtml(d)}</option>
        `).join("");
        if (prev && state.knownDepartments.has(prev)) {
            filterDept.value = prev;
        }
    }

    function renderProfileSelector() {
        const prev = state.selectedTeacherId || profileSelector.value;
        profileSelector.innerHTML = `<option value="">Choose a teacher...</option>` + state.teachers.map((t) => `
            <option value="${escapeHtml(t.id)}">${escapeHtml(t.staffNumber)} — ${escapeHtml(fullName(t))} (${escapeHtml(t.employmentStatus)})</option>
        `).join("");
        if (prev && state.teacherMap.has(prev)) {
            profileSelector.value = prev;
        }
    }

    function renderEmptyState(container, message) {
        container.innerHTML = `<div class="empty-state">${escapeHtml(message)}</div>`;
    }

    function renderDirectoryTable() {
        const typeFilterVal = filterType.value;
        const visible = state.teachers.filter((t) => !typeFilterVal || t.employmentType === typeFilterVal);

        dirCountBadge.textContent = `${visible.length} ${visible.length === 1 ? "teacher" : "teachers"}`;
        pageSummary.textContent = typeFilterVal
            ? `Filtered ${visible.length} of ${state.teachers.length} staff on this page (Total matching search/status/dept: ${state.totalElements})`
            : `Showing ${visible.length} of ${state.totalElements} registered staff members`;

        if (state.totalPages > 1) {
            paginationBar.style.display = "flex";
            pageIndicator.textContent = `Page ${state.page + 1} of ${state.totalPages}`;
            prevPageBtn.disabled = state.page <= 0;
            nextPageBtn.disabled = state.page >= state.totalPages - 1;
        } else {
            paginationBar.style.display = "none";
        }

        if (visible.length === 0) {
            const msg = (state.totalElements === 0 && !searchInput.value.trim() && !filterStatus.value && !filterDept.value.trim())
                ? "No teachers registered in your school yet. Click \"Register New Teacher\" to add your first staff member."
                : "No teachers match your current search or filters.";
            renderEmptyState(directoryTableContainer, msg);
            return;
        }

        directoryTableContainer.innerHTML = `
            <div class="table-responsive">
                <table class="data-table">
                    <thead>
                        <tr>
                            <th>Staff ID</th>
                            <th>Full Name &amp; Contact</th>
                            <th>Department &amp; Qualification</th>
                            <th>Type</th>
                            <th>Active Load</th>
                            <th>Status</th>
                            <th>Actions</th>
                        </tr>
                    </thead>
                    <tbody>
                        ${visible.map((t) => {
                            const loadCount = state.activeCountByTeacher.get(t.id) || 0;
                            const contactLine = [t.email, t.phoneNumber].filter(Boolean).join(" • ");
                            const qualLine = [t.qualification, t.specialization].filter(Boolean).join(" — ");
                            return `
                                <tr>
                                    <td><strong>${escapeHtml(t.staffNumber)}</strong></td>
                                    <td>
                                        <div style="display:flex;align-items:center;gap:10px;">
                                            <span class="stu-avatar stu-avatar-fallback" data-tch-avatar="${escapeHtml(t.id)}" data-has-photo="${t.profileImageKey ? "1" : "0"}">${escapeHtml(getInitials(t.firstName, t.lastName, "TC"))}</span>
                                            <div>
                                                <strong>${escapeHtml(fullName(t))}</strong>
                                                ${contactLine ? `<div style="font-size:0.78rem;color:var(--text-muted);">${escapeHtml(contactLine)}</div>` : ""}
                                            </div>
                                        </div>
                                    </td>
                                    <td>
                                        <div>${escapeHtml(t.department || "-")}</div>
                                        ${qualLine ? `<div style="font-size:0.78rem;color:var(--text-muted);">${escapeHtml(qualLine)}</div>` : ""}
                                    </td>
                                    <td>${employmentTypeBadge(t.employmentType)}</td>
                                    <td>
                                        <span class="badge ${loadCount > 0 ? "badge-success" : "badge-warning"}">
                                            ${loadCount} ${loadCount === 1 ? "class" : "classes"}
                                        </span>
                                    </td>
                                    <td>
                                        ${statusBadge(t.employmentStatus)}
                                        ${t.portalAccountLinked ? `<div style="margin-top:4px;"><span class="badge badge-info">🔐 Portal Login</span></div>` : ""}
                                    </td>
                                    <td>
                                        <div class="teachers-row-actions">
                                            <button type="button" class="btn btn-primary btn-sm tch-open-btn" data-teacher-id="${escapeHtml(t.id)}" data-focus="profile">👁️ Profile</button>
                                            <button type="button" class="btn btn-ghost btn-sm tch-open-btn" data-teacher-id="${escapeHtml(t.id)}" data-focus="edit">✏️ Edit</button>
                                            <button type="button" class="btn btn-success btn-sm tch-open-btn" data-teacher-id="${escapeHtml(t.id)}" data-focus="assign">📚 Assign</button>
                                        </div>
                                    </td>
                                </tr>
                            `;
                        }).join("")}
                    </tbody>
                </table>
            </div>
        `;

        directoryTableContainer.querySelectorAll(".tch-open-btn").forEach((btn) => {
            btn.addEventListener("click", async () => {
                const teacherId = btn.dataset.teacherId;
                const focusTarget = btn.dataset.focus;
                activateTab("profile");
                await loadTeacherProfile(teacherId);
                if (focusTarget === "edit") {
                    root.querySelector("#tch-edit-first")?.focus();
                } else if (focusTarget === "assign") {
                    assignUnitSelect?.focus();
                }
            });
        });

        // Lazy-load authorized teacher photo thumbnails
        directoryTableContainer.querySelectorAll("[data-tch-avatar][data-has-photo='1']").forEach((el) => {
            const teacherId = el.dataset.tchAvatar;
            fetchAuthorizedBlobUrl(`/teachers/${encodeURIComponent(teacherId)}/photo`).then((url) => {
                if (url && el.isConnected) {
                    const img = document.createElement("img");
                    img.src = url;
                    img.alt = "Teacher photo";
                    img.className = "stu-avatar";
                    el.replaceWith(img);
                }
            }).catch(() => {});
        });
    }

    function checkDuplicateAssignmentGuard() {
        if (!state.selectedTeacher) {
            assignDupWarning.style.display = "none";
            assignSubmitBtn.disabled = true;
            return;
        }
        const yearId = assignYearSelect.value;
        const unitId = assignUnitSelect.value;
        const subjectId = assignSubjectSelect.value;
        const missingCatalog = state.years.length === 0 || state.units.length === 0 || state.subjects.length === 0;

        const dup = state.selectedAssignments.find((a) =>
            a.status === "ACTIVE"
            && a.academicYearId === yearId
            && a.academicUnitId === unitId
            && a.subjectId === subjectId
        );

        if (dup) {
            assignDupWarning.style.display = "block";
            assignDupWarning.textContent = `${fullName(state.selectedTeacher)} already has an ACTIVE assignment for ${unitLabel(unitId)} — ${subjectLabel(subjectId)} in ${yearLabel(yearId)}.`;
            assignSubmitBtn.disabled = true;
        } else {
            assignDupWarning.style.display = "none";
            assignSubmitBtn.disabled = missingCatalog;
        }
    }

    function renderAssignmentSection() {
        const list = state.selectedAssignments;
        assignHistoryBadge.textContent = `${list.length} ${list.length === 1 ? "assignment" : "assignments"}`;

        if (list.length === 0) {
            renderEmptyState(assignHistoryContainer, "No class/subject teaching assignments recorded for this teacher yet. Use the form above to assign a teaching load.");
            return;
        }

        assignHistoryContainer.innerHTML = `
            <div class="table-responsive">
                <table class="data-table">
                    <thead>
                        <tr>
                            <th>Class / Academic Unit</th>
                            <th>Subject</th>
                            <th>Academic Year</th>
                            <th>Period</th>
                            <th>Status</th>
                            <th>Action</th>
                        </tr>
                    </thead>
                    <tbody>
                        ${list.map((a) => `
                            <tr>
                                <td><strong>${escapeHtml(unitLabel(a.academicUnitId))}</strong></td>
                                <td>${escapeHtml(subjectLabel(a.subjectId))}</td>
                                <td>${escapeHtml(yearLabel(a.academicYearId))}</td>
                                <td>${escapeHtml(periodLabel(a.academicPeriodId))}</td>
                                <td>${assignmentStatusBadge(a.status)}</td>
                                <td>
                                    ${a.status === "ACTIVE"
                                        ? `<button type="button" class="btn btn-danger btn-sm tch-end-assign-btn" data-assignment-id="${escapeHtml(a.id)}">⏹ End Load</button>`
                                        : `<span style="font-size:0.82rem;color:var(--text-muted);">Completed</span>`}
                                </td>
                            </tr>
                        `).join("")}
                    </tbody>
                </table>
            </div>
        `;

        assignHistoryContainer.querySelectorAll(".tch-end-assign-btn").forEach((btn) => {
            btn.addEventListener("click", async () => {
                const assignmentId = btn.dataset.assignmentId;
                btn.disabled = true;
                btn.textContent = "⏳ Ending...";
                try {
                    await apiRequest(`/teaching-assignments/${encodeURIComponent(assignmentId)}`, { method: "DELETE" });
                    showBanner("success", "Teaching assignment ended (preserved as Completed in history).");
                    showToast("Teaching assignment ended!", "success");
                    await refreshAllActiveAssignments();
                    await loadTeacherProfile(state.selectedTeacherId);
                    renderSummaryCards();
                    renderDirectoryTable();
                } catch (err) {
                    showBanner("error", `Failed to end assignment: ${err.message}`);
                    showToast(err.message, "error");
                    btn.disabled = false;
                    btn.textContent = "⏹ End Load";
                }
            });
        });
    }

    function renderSelectedTeacherEditor() {
        const t = state.selectedTeacher;
        if (!t) {
            selectedStaffBadge.textContent = "No teacher selected";
            profileEmpty.style.display = "block";
            profileContent.style.display = "none";
            return;
        }

        selectedStaffBadge.textContent = `${t.staffNumber} — ${fullName(t)}`;
        profileEmpty.style.display = "none";
        profileContent.style.display = "block";
        profileStatusBadge.innerHTML = `${statusBadge(t.employmentStatus)} ${employmentTypeBadge(t.employmentType)}`;

        const initials = getInitials(t.firstName, t.lastName, "TC");
        profileDetailsBody.innerHTML = `
            <div class="stu-photo-layout" style="margin-bottom:16px;padding-bottom:14px;border-bottom:1px solid var(--border-subtle);">
                <div class="stu-photo-current" id="tch-photo-current">
                    <span class="stu-avatar stu-avatar-fallback stu-avatar-lg">${escapeHtml(initials)}</span>
                </div>
                <form id="tch-photo-form" class="stu-photo-form" novalidate>
                    <div class="form-group">
                        <label class="form-label" for="tch-photo-file">Teacher Profile Photo (JPG, PNG, WebP — max 2 MB)</label>
                        <input class="form-control" type="file" id="tch-photo-file" accept="image/png,image/jpeg,image/webp,.png,.jpg,.jpeg,.webp">
                    </div>
                    <div id="tch-photo-preview" class="stu-photo-preview-wrap" style="display:none;"></div>
                    <div class="settings-form-actions" style="margin-top:8px;">
                        <button type="submit" class="btn btn-success btn-sm" id="tch-photo-save">📤 Upload / Replace Photo</button>
                        <button type="button" class="btn btn-danger btn-sm" id="tch-photo-remove" style="display:${t.profileImageKey ? "inline-flex" : "none"};">🗑️ Remove Photo</button>
                    </div>
                </form>
            </div>
            <div class="teachers-detail-grid">
                <div><strong>Full Name:</strong><br>${escapeHtml(fullName(t))}</div>
                <div><strong>Staff Number:</strong><br>${escapeHtml(t.staffNumber)}</div>
                <div><strong>Gender:</strong><br>${escapeHtml(t.gender || "-")}</div>
                <div><strong>Date of Birth:</strong><br>${escapeHtml(t.dateOfBirth || "-")}</div>
                <div><strong>Email:</strong><br>${escapeHtml(t.email || "-")}</div>
                <div><strong>Phone Number:</strong><br>${escapeHtml(t.phoneNumber || "-")}</div>
                <div><strong>Department:</strong><br>${escapeHtml(t.department || "-")}</div>
                <div><strong>Qualification:</strong><br>${escapeHtml(t.qualification || "-")}</div>
                <div><strong>Specialization:</strong><br>${escapeHtml(t.specialization || "-")}</div>
                <div><strong>Experience:</strong><br>${escapeHtml(t.experienceYears != null ? `${t.experienceYears} year${t.experienceYears === 1 ? "" : "s"}` : "0 years")}</div>
                <div><strong>Date Joined:</strong><br>${escapeHtml(t.joinedAt || "-")}</div>
                <div><strong>Nationality / Home Town:</strong><br>${escapeHtml([t.nationality, t.homeTown].filter(Boolean).join(" • ") || "-")}</div>
                <div><strong>Next of Kin:</strong><br>${escapeHtml(t.nextOfKinName || "-")}</div>
                <div><strong>Next of Kin Phone:</strong><br>${escapeHtml(t.nextOfKinPhone || "-")}</div>
                <div class="full-width"><strong>Address:</strong><br>${escapeHtml(t.address || "-")}</div>
                <div class="full-width"><strong>Biography:</strong><br>${escapeHtml(t.bio || "-")}</div>
            </div>
        `;

        // Bind Teacher Photo preview, upload, replace, remove
        const photoCurrent = profileDetailsBody.querySelector("#tch-photo-current");
        const photoForm = profileDetailsBody.querySelector("#tch-photo-form");
        const photoFile = profileDetailsBody.querySelector("#tch-photo-file");
        const photoPreview = profileDetailsBody.querySelector("#tch-photo-preview");
        const photoSaveBtn = profileDetailsBody.querySelector("#tch-photo-save");
        const photoRemoveBtn = profileDetailsBody.querySelector("#tch-photo-remove");
        let pendingPhotoUrl = null;

        if (t.profileImageKey) {
            fetchAuthorizedBlobUrl(`/teachers/${encodeURIComponent(t.id)}/photo`).then((url) => {
                if (url && photoCurrent.isConnected) {
                    photoCurrent.innerHTML = `<img src="${url}" alt="${escapeHtml(fullName(t))}" class="stu-avatar stu-avatar-lg">`;
                }
            }).catch(() => {});
        }

        photoFile.addEventListener("change", () => {
            if (pendingPhotoUrl) {
                URL.revokeObjectURL(pendingPhotoUrl);
                pendingPhotoUrl = null;
            }
            const file = photoFile.files?.[0];
            if (!file) {
                photoPreview.style.display = "none";
                return;
            }
            const err = validatePhotoFile(file, MAX_AVATAR_BYTES);
            if (err) {
                showBanner("error", err);
                photoPreview.style.display = "none";
                return;
            }
            pendingPhotoUrl = URL.createObjectURL(file);
            photoPreview.style.display = "flex";
            photoPreview.innerHTML = `
                <img src="${pendingPhotoUrl}" alt="Teacher photo preview" class="stu-avatar stu-avatar-lg">
                <div>
                    <div style="font-weight:700;font-size:0.84rem;color:var(--royal-blue-900);">Ready to upload</div>
                    <div style="font-size:0.78rem;color:var(--text-muted);">${escapeHtml(file.name)} (${escapeHtml(formatFileSize(file.size))})</div>
                </div>
            `;
        });

        photoForm.addEventListener("submit", async (e) => {
            e.preventDefault();
            const file = photoFile.files?.[0];
            const err = validatePhotoFile(file, MAX_AVATAR_BYTES);
            if (err) {
                showBanner("error", err);
                return;
            }
            const fd = new FormData();
            fd.append("file", file);
            photoSaveBtn.disabled = true;
            photoSaveBtn.textContent = "⏳ Uploading...";
            try {
                await apiRequest(`/teachers/${encodeURIComponent(t.id)}/photo`, {
                    method: "POST",
                    body: fd
                });
                showBanner("success", `Photo updated for ${fullName(t)}.`);
                showToast("Teacher photo uploaded!", "success");
                await Promise.all([loadTeacherProfile(t.id), loadTeachersPage(state.page)]);
            } catch (uploadErr) {
                showBanner("error", `Teacher photo upload failed: ${uploadErr.message}`);
                showToast(uploadErr.message, "error");
            } finally {
                photoSaveBtn.disabled = false;
                photoSaveBtn.textContent = "📤 Upload / Replace Photo";
            }
        });

        photoRemoveBtn.addEventListener("click", async () => {
            if (!confirm(`Remove profile photo for ${fullName(t)}?`)) return;
            photoRemoveBtn.disabled = true;
            photoRemoveBtn.textContent = "⏳ Removing...";
            try {
                await apiRequest(`/teachers/${encodeURIComponent(t.id)}/photo`, { method: "DELETE" });
                showBanner("success", `Photo removed for ${fullName(t)}.`);
                showToast("Teacher photo removed!", "success");
                await Promise.all([loadTeacherProfile(t.id), loadTeachersPage(state.page)]);
            } catch (delErr) {
                showBanner("error", `Failed to remove photo: ${delErr.message}`);
                showToast(delErr.message, "error");
            } finally {
                photoRemoveBtn.disabled = false;
                photoRemoveBtn.textContent = "🗑️ Remove Photo";
            }
        });

        statusSelect.value = t.employmentStatus;

        root.querySelector("#tch-edit-first").value = t.firstName || "";
        root.querySelector("#tch-edit-last").value = t.lastName || "";
        root.querySelector("#tch-edit-email").value = t.email || "";
        root.querySelector("#tch-edit-phone").value = t.phoneNumber || "";
        root.querySelector("#tch-edit-dept").value = t.department || "";
        root.querySelector("#tch-edit-qual").value = t.qualification || "";
        root.querySelector("#tch-edit-spec").value = t.specialization || "";
        root.querySelector("#tch-edit-exp").value = t.experienceYears != null ? String(t.experienceYears) : "0";
        root.querySelector("#tch-edit-type").value = t.employmentType || "FULL_TIME";
        root.querySelector("#tch-edit-address").value = t.address || "";
        root.querySelector("#tch-edit-bio").value = t.bio || "";

        renderAssignmentSection();
        checkDuplicateAssignmentGuard();

        mountPortalAccountPanel({
            container: root.querySelector("#tch-portal-account-card"),
            entityType: "teacher",
            entityId: t.id,
            displayName: fullName(t),
            defaultUsername: t.staffNumber,
            defaultEmail: t.email,
            onAccountChanged: () => loadTeachersPage(state.page)
        });
    }

    async function refreshAllActiveAssignments() {
        const res = await apiRequest("/teaching-assignments");
        state.activeAssignmentsAll = res.data || [];
        state.activeCountByTeacher.clear();
        state.activeAssignmentsAll.forEach((a) => {
            if (a.status === "ACTIVE") {
                state.activeCountByTeacher.set(a.teacherId, (state.activeCountByTeacher.get(a.teacherId) || 0) + 1);
            }
        });
    }

    async function loadTeacherProfile(teacherId) {
        if (!teacherId) {
            state.selectedTeacherId = null;
            state.selectedTeacher = null;
            state.selectedAssignments = [];
            renderSelectedTeacherEditor();
            return;
        }
        state.selectedTeacherId = teacherId;
        profileSelector.value = teacherId;
        renderEmptyState(assignHistoryContainer, "Loading teacher profile & assignments...");
        try {
            const [tRes, aRes] = await Promise.all([
                apiRequest(`/teachers/${encodeURIComponent(teacherId)}`),
                apiRequest(`/teachers/${encodeURIComponent(teacherId)}/assignments`)
            ]);
            state.selectedTeacher = tRes.data;
            state.selectedAssignments = aRes.data || [];
            state.teacherMap.set(teacherId, state.selectedTeacher);
            renderSelectedTeacherEditor();
        } catch (err) {
            showBanner("error", `Failed to load teacher profile: ${err.message}`);
            showToast(err.message, "error");
        }
    }

    async function loadTeachersPage(targetPage = state.page) {
        state.loading = true;
        renderEmptyState(directoryTableContainer, "Loading teaching staff...");
        const params = new URLSearchParams();
        params.set("page", String(Math.max(0, targetPage)));
        params.set("size", String(state.size));
        const q = (searchInput.value || "").trim();
        const dept = (filterDept.value || "").trim();
        if (q) params.set("search", q);
        if (filterStatus.value) params.set("status", filterStatus.value);
        if (dept) params.set("department", dept);

        const res = await apiRequest(`/teachers?${params.toString()}`);
        const pageData = res.data || {};
        const pagination = pageData.pagination || {};
        state.teachers = pageData.items || [];
        state.page = pagination.page ?? pageData.page ?? 0;
        state.size = pagination.size ?? state.size;
        state.totalElements = pagination.totalElements ?? pageData.totalElements ?? state.teachers.length;
        state.totalPages = Math.max(1, pagination.totalPages ?? pageData.totalPages ?? 1);
        state.loading = false;

        state.teacherMap.clear();
        state.teachers.forEach((t) => state.teacherMap.set(t.id, t));

        renderDepartmentOptions();
        renderSummaryCards();
        renderProfileSelector();
        renderDirectoryTable();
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
            state.periodMap.clear();
            state.periods.forEach((p) => state.periodMap.set(p.id, p));

            state.units = unitsRes.data || [];
            state.unitMap.clear();
            state.units.forEach((u) => state.unitMap.set(u.id, u));

            state.subjects = subjectsRes.data || [];
            state.subjectMap.clear();
            state.subjects.forEach((s) => state.subjectMap.set(s.id, s));

            populateReferenceDropdowns();
            await refreshAllActiveAssignments();
            await loadTeachersPage(state.page);
            if (state.selectedTeacherId && state.teacherMap.has(state.selectedTeacherId)) {
                await loadTeacherProfile(state.selectedTeacherId);
            }
        } catch (err) {
            showBanner("error", `Failed to load teacher data: ${err.message}`);
            renderEmptyState(directoryTableContainer, "Unable to load teachers from backend.");
        } finally {
            refreshBtn.disabled = false;
            refreshBtn.textContent = "🔄 Refresh All";
        }
    }

    // Create Teacher
    createForm.addEventListener("submit", async (e) => {
        e.preventDefault();
        const raw = Object.fromEntries(new FormData(createForm).entries());
        const firstName = (raw.firstName || "").trim();
        const lastName = (raw.lastName || "").trim();
        const email = (raw.email || "").trim();
        const expVal = raw.experienceYears !== "" ? Number(raw.experienceYears) : 0;

        if (!firstName || !lastName) {
            showBanner("error", "First Name and Last Name are required.");
            return;
        }
        if (!isValidEmailOrEmpty(email)) {
            showBanner("error", "Please enter a valid email address.");
            return;
        }
        if (!Number.isInteger(expVal) || expVal < 0) {
            showBanner("error", "Experience years must be a whole number of 0 or greater.");
            return;
        }

        createSubmitBtn.disabled = true;
        createSubmitBtn.textContent = "⏳ Registering...";
        try {
            const res = await apiRequest("/teachers", {
                method: "POST",
                body: JSON.stringify({
                    staffNumber: (raw.staffNumber || "").trim() || null,
                    firstName,
                    lastName,
                    gender: raw.gender || null,
                    dateOfBirth: raw.dateOfBirth || null,
                    email: email || null,
                    phoneNumber: (raw.phoneNumber || "").trim() || null,
                    department: (raw.department || "").trim() || null,
                    qualification: (raw.qualification || "").trim() || null,
                    experienceYears: expVal,
                    employmentType: raw.employmentType || "FULL_TIME",
                    specialization: (raw.specialization || "").trim() || null,
                    address: (raw.address || "").trim() || null,
                    homeTown: (raw.homeTown || "").trim() || null,
                    nationality: (raw.nationality || "").trim() || null,
                    nextOfKinName: (raw.nextOfKinName || "").trim() || null,
                    nextOfKinPhone: (raw.nextOfKinPhone || "").trim() || null,
                    bio: (raw.bio || "").trim() || null,
                    joinedAt: raw.joinedAt || null
                })
            });
            const created = res.data;
            createForm.reset();
            root.querySelector("#tch-new-joined").value = todayIsoDate();
            root.querySelector("#tch-new-exp").value = "0";
            root.querySelector("#tch-new-nat").value = "Ugandan";
            showBanner("success", `Teacher ${fullName(created)} registered with Staff ID ${created.staffNumber}.`);
            showToast(`Registered ${created.staffNumber}!`, "success");
            await loadTeachersPage(0);
            activateTab("profile");
            await loadTeacherProfile(created.id);
        } catch (err) {
            showBanner("error", `Failed to register teacher: ${err.message}`);
            showToast(err.message, "error");
        } finally {
            createSubmitBtn.disabled = false;
            createSubmitBtn.textContent = "✔ Register Teacher";
        }
    });

    // Edit Teacher Profile (exact 11 UpdateTeacherRequest fields)
    editForm.addEventListener("submit", async (e) => {
        e.preventDefault();
        if (!state.selectedTeacherId) return;
        const raw = Object.fromEntries(new FormData(editForm).entries());
        const firstName = (raw.firstName || "").trim();
        const lastName = (raw.lastName || "").trim();
        const email = (raw.email || "").trim();
        const expVal = raw.experienceYears !== "" ? Number(raw.experienceYears) : 0;

        if (!firstName || !lastName) {
            showBanner("error", "First Name and Last Name cannot be empty.");
            return;
        }
        if (!isValidEmailOrEmpty(email)) {
            showBanner("error", "Please enter a valid email address.");
            return;
        }
        if (!Number.isInteger(expVal) || expVal < 0) {
            showBanner("error", "Experience years must be a whole number of 0 or greater.");
            return;
        }

        editSubmitBtn.disabled = true;
        editSubmitBtn.textContent = "⏳ Saving...";
        try {
            const res = await apiRequest(`/teachers/${encodeURIComponent(state.selectedTeacherId)}`, {
                method: "PATCH",
                body: JSON.stringify({
                    firstName,
                    lastName,
                    email,
                    phoneNumber: (raw.phoneNumber || "").trim(),
                    department: (raw.department || "").trim(),
                    qualification: (raw.qualification || "").trim(),
                    experienceYears: expVal,
                    employmentType: raw.employmentType || "FULL_TIME",
                    specialization: (raw.specialization || "").trim(),
                    address: (raw.address || "").trim(),
                    bio: (raw.bio || "").trim()
                })
            });
            state.selectedTeacher = res.data;
            showBanner("success", `Updated profile for ${fullName(res.data)} (${res.data.staffNumber}).`);
            showToast("Teacher profile updated!", "success");
            await loadTeachersPage(state.page);
            renderSelectedTeacherEditor();
        } catch (err) {
            showBanner("error", `Failed to update teacher: ${err.message}`);
            showToast(err.message, "error");
        } finally {
            editSubmitBtn.disabled = false;
            editSubmitBtn.textContent = "💾 Save Profile Changes";
        }
    });

    // Change Employment Status
    statusForm.addEventListener("submit", async (e) => {
        e.preventDefault();
        if (!state.selectedTeacherId) return;
        const newStatus = statusSelect.value;
        if (!newStatus) return;

        statusSubmitBtn.disabled = true;
        statusSubmitBtn.textContent = "⏳ Updating...";
        try {
            const res = await apiRequest(`/teachers/${encodeURIComponent(state.selectedTeacherId)}/status`, {
                method: "PATCH",
                body: JSON.stringify({ status: newStatus })
            });
            state.selectedTeacher = res.data;
            showBanner("success", `Employment status for ${fullName(res.data)} changed to ${res.data.employmentStatus}.`);
            showToast(`Status updated to ${res.data.employmentStatus}!`, "success");
            await loadTeachersPage(state.page);
            renderSelectedTeacherEditor();
        } catch (err) {
            showBanner("error", `Failed to update status: ${err.message}`);
            showToast(err.message, "error");
        } finally {
            statusSubmitBtn.disabled = false;
            statusSubmitBtn.textContent = "💾 Update Status";
        }
    });

    // Create Teaching Assignment
    assignYearSelect.addEventListener("change", () => {
        syncAssignPeriodDropdown();
        checkDuplicateAssignmentGuard();
    });
    assignUnitSelect.addEventListener("change", () => checkDuplicateAssignmentGuard());
    assignSubjectSelect.addEventListener("change", () => checkDuplicateAssignmentGuard());

    assignForm.addEventListener("submit", async (e) => {
        e.preventDefault();
        if (!state.selectedTeacherId) return;
        const academicYearId = assignYearSelect.value;
        const academicPeriodId = assignPeriodSelect.value || null;
        const academicUnitId = assignUnitSelect.value;
        const subjectId = assignSubjectSelect.value;

        if (!academicYearId || !academicUnitId || !subjectId) {
            showBanner("error", "Academic Year, Class, and Subject are required for a teaching assignment.");
            return;
        }

        assignSubmitBtn.disabled = true;
        assignSubmitBtn.textContent = "⏳ Assigning...";
        try {
            await apiRequest("/teaching-assignments", {
                method: "POST",
                body: JSON.stringify({
                    teacherId: state.selectedTeacherId,
                    academicUnitId,
                    subjectId,
                    academicYearId,
                    academicPeriodId
                })
            });
            showBanner("success", `Assigned ${fullName(state.selectedTeacher)} to ${unitLabel(academicUnitId)} — ${subjectLabel(subjectId)}.`);
            showToast("Teaching assignment created!", "success");
            await refreshAllActiveAssignments();
            await loadTeacherProfile(state.selectedTeacherId);
            renderSummaryCards();
            renderDirectoryTable();
        } catch (err) {
            showBanner("error", `Assignment failed: ${err.message}`);
            showToast(err.message, "error");
        } finally {
            assignSubmitBtn.disabled = false;
            assignSubmitBtn.textContent = "➕ Assign Teaching Load";
            checkDuplicateAssignmentGuard();
        }
    });

    // Navigation & Filters
    root.querySelectorAll("[data-tch-tab]").forEach((btn) => {
        btn.addEventListener("click", () => activateTab(btn.dataset.tchTab));
    });
    gotoRegisterBtn.addEventListener("click", () => activateTab("register"));
    backToDirBtn.addEventListener("click", () => activateTab("directory"));
    profileSelector.addEventListener("change", () => loadTeacherProfile(profileSelector.value));

    const debouncedReload = () => {
        clearTimeout(state.searchTimer);
        state.searchTimer = setTimeout(() => {
            loadTeachersPage(0).catch((err) => showBanner("error", err.message));
        }, 280);
    };
    searchInput.addEventListener("input", debouncedReload);
    filterDept.addEventListener("change", () => loadTeachersPage(0).catch((err) => showBanner("error", err.message)));
    filterStatus.addEventListener("change", () => loadTeachersPage(0).catch((err) => showBanner("error", err.message)));
    filterType.addEventListener("change", () => renderDirectoryTable());
    pageSizeSelect.addEventListener("change", () => {
        state.size = Math.min(Math.max(Number(pageSizeSelect.value) || 50, 1), 100);
        loadTeachersPage(0).catch((err) => showBanner("error", err.message));
    });

    clearFiltersBtn.addEventListener("click", () => {
        searchInput.value = "";
        filterStatus.value = "";
        filterDept.value = "";
        filterType.value = "";
        loadTeachersPage(0).catch((err) => showBanner("error", err.message));
    });

    prevPageBtn.addEventListener("click", () => {
        if (state.page > 0) loadTeachersPage(state.page - 1).catch((err) => showBanner("error", err.message));
    });
    nextPageBtn.addEventListener("click", () => {
        if (state.page < state.totalPages - 1) loadTeachersPage(state.page + 1).catch((err) => showBanner("error", err.message));
    });

    refreshBtn.addEventListener("click", () => bootstrapData());

    bootstrapData();
}
