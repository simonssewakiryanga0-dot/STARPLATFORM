import { apiRequest } from "../core/apiClient.js";
import { authStore } from "../core/authStore.js";
import { escapeHtml } from "../components/modal.js";
import { showToast } from "../components/toast.js";
import { mountPortalAccountPanel } from "../components/portalAccountPanel.js";
import { mountParentLinkPanel } from "../components/parentLinkPanel.js";
import {
    MAX_AVATAR_BYTES,
    fetchAuthorizedBlobUrl,
    formatFileSize,
    getInitials,
    validatePhotoFile
} from "../core/mediaHelper.js";

/**
 * Exact backend Student.Status enum values (Student.java).
 * Note: Backend does not define SUSPENDED or LEFT; only these 5 values are supported.
 */
const STUDENT_STATUSES = [
    { value: "ACTIVE", label: "Active", badge: "badge-success" },
    { value: "ON_LEAVE", label: "On Leave", badge: "badge-warning" },
    { value: "GRADUATED", label: "Graduated", badge: "badge-info" },
    { value: "TRANSFERRED", label: "Transferred", badge: "badge-warning" },
    { value: "INACTIVE", label: "Inactive", badge: "badge-danger" }
];

const ENROLLMENT_STATUS_BADGES = {
    ACTIVE: { label: "Active", badge: "badge-success" },
    COMPLETED: { label: "Completed", badge: "badge-info" },
    TRANSFERRED: { label: "Transferred", badge: "badge-warning" },
    WITHDRAWN: { label: "Withdrawn", badge: "badge-danger" }
};

function todayIsoDate() {
    const now = new Date();
    const y = now.getFullYear();
    const m = String(now.getMonth() + 1).padStart(2, "0");
    const d = String(now.getDate()).padStart(2, "0");
    return `${y}-${m}-${d}`;
}

function fullName(student) {
    return [student.firstName, student.middleName, student.lastName].filter(Boolean).join(" ");
}

function formatUnitLabel(unit) {
    if (!unit) return "Unknown Class";
    const stream = unit.streamName ? ` (${unit.streamName})` : "";
    return `${unit.unitCode} — ${unit.unitName}${stream}`;
}

function studentStatusBadge(status) {
    const meta = STUDENT_STATUSES.find((s) => s.value === status) || { label: status || "Unknown", badge: "badge-info" };
    return `<span class="badge ${meta.badge}">${escapeHtml(meta.label)}</span>`;
}

function enrollmentStatusBadge(status) {
    const meta = ENROLLMENT_STATUS_BADGES[status] || { label: status || "Unknown", badge: "badge-info" };
    return `<span class="badge ${meta.badge}">${escapeHtml(meta.label)}</span>`;
}

function isValidEmailOrEmpty(val) {
    if (!val) return true;
    return /^[^\s@]+@[^\s@]+\.[^\s@]+$/.test(val);
}

/**
 * Interactive School Admin Students & Enrollments Module.
 * Uses ONLY verified existing Spring Boot REST endpoints under /api/v1:
 *  - GET   /api/v1/students?status=&search=&page=&size=
 *  - POST  /api/v1/students
 *  - GET   /api/v1/students/{id}
 *  - PATCH /api/v1/students/{id}
 *  - PATCH /api/v1/students/{id}/status
 *  - GET   /api/v1/students/{id}/enrollments
 *  - POST  /api/v1/enrollments
 *  - GET   /api/v1/academic-years
 *  - GET   /api/v1/academic-units
 */
export async function renderStudentsView() {
    const user = authStore.getUser();
    const schoolName = user?.institution?.name || "Your School";

    if (authStore.isDemoMode() || !authStore.getAccessToken()) {
        return {
            html: `
                <section class="hero-banner">
                    <div>
                        <h2>Student &amp; Enrollment Management — ${escapeHtml(schoolName)}</h2>
                        <p>Register students, manage profiles and statuses, and enroll learners into classes per academic year.</p>
                    </div>
                </section>
                <div class="glass-card">
                    <div class="card-header"><h3>Live Backend Login Required</h3></div>
                    <div class="card-body">
                        <div class="students-alert warning" role="alert">
                            Sign in with a live School Admin account connected to the Spring Boot backend to manage students and class enrollments for your school.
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
                    <h2>Student &amp; Enrollment Management</h2>
                    <p>Register learners, manage student profiles &amp; statuses, and enroll students into classes for ${escapeHtml(schoolName)} (strictly isolated to your school).</p>
                </div>
                <button type="button" class="btn btn-ghost" id="stu-refresh-btn">🔄 Refresh All</button>
            </section>

            <section class="kpi-grid" aria-live="polite">
                <div class="kpi-card blue"><div class="kpi-icon">🎓</div><div><div class="kpi-value" id="stu-kpi-total">0</div><div class="kpi-label">Total Students Loaded</div></div></div>
                <div class="kpi-card green"><div class="kpi-icon">✅</div><div><div class="kpi-value" id="stu-kpi-active">0</div><div class="kpi-label">Active Students</div></div></div>
                <div class="kpi-card purple"><div class="kpi-icon">🏛️</div><div><div class="kpi-value" id="stu-kpi-enrolled">0</div><div class="kpi-label">Active Class Enrollments</div></div></div>
                <div class="kpi-card orange"><div class="kpi-icon">📋</div><div><div class="kpi-value" id="stu-kpi-other">0</div><div class="kpi-label">On Leave / Graduated / Other</div></div></div>
            </section>

            <div id="stu-banner-area"></div>

            <div class="students-tabs" role="tablist" aria-label="Student Management Sections">
                <button type="button" class="students-tab active" data-stu-tab="directory" role="tab" aria-selected="true">🎓 Student Directory</button>
                <button type="button" class="students-tab" data-stu-tab="register" role="tab" aria-selected="false">➕ Register Student</button>
                <button type="button" class="students-tab" data-stu-tab="profile" role="tab" aria-selected="false">👤 Profile, Edit &amp; Enrollments</button>
            </div>

            <!-- TAB 1: Student Directory & Search/Filters -->
            <div class="students-panel" data-stu-panel="directory">
                <div class="glass-card">
                    <div class="card-header">
                        <h3>🎓 Registered Students</h3>
                        <span class="badge badge-info" id="stu-dir-count-badge">0 students</span>
                    </div>
                    <div class="card-body">
                        <div class="students-filter-grid">
                            <div class="form-group" style="margin-bottom:0;">
                                <label class="form-label" for="stu-search-input">Search Name or Admission No.</label>
                                <input class="form-control" id="stu-search-input" placeholder="e.g. KSA-2026-0001 or Sarah...">
                            </div>
                            <div class="form-group" style="margin-bottom:0;">
                                <label class="form-label" for="stu-filter-status">Status</label>
                                <select class="form-control" id="stu-filter-status">
                                    <option value="">All Statuses</option>
                                    ${STUDENT_STATUSES.map((s) => `<option value="${s.value}">${escapeHtml(s.label)}</option>`).join("")}
                                </select>
                            </div>
                            <div class="form-group" style="margin-bottom:0;">
                                <label class="form-label" for="stu-filter-year">Academic Year</label>
                                <select class="form-control" id="stu-filter-year">
                                    <option value="">All Academic Years</option>
                                </select>
                            </div>
                            <div class="form-group" style="margin-bottom:0;">
                                <label class="form-label" for="stu-filter-class">Class / Academic Unit</label>
                                <select class="form-control" id="stu-filter-class">
                                    <option value="">All Classes</option>
                                </select>
                            </div>
                        </div>

                        <div class="students-toolbar" style="margin-top:12px;">
                            <div style="font-size:0.84rem;color:var(--text-muted);" id="stu-page-summary">Loading students...</div>
                            <div class="students-row-actions">
                                <button type="button" class="btn btn-ghost btn-sm" id="stu-clear-filters-btn">✖ Clear Filters</button>
                                <button type="button" class="btn btn-primary btn-sm" id="stu-goto-register-btn">➕ Register New Student</button>
                            </div>
                        </div>

                        <div id="stu-directory-table-container">
                            <div class="empty-state">Loading student directory from live server...</div>
                        </div>

                        <div class="students-pagination" id="stu-pagination-bar" style="display:none;">
                            <button type="button" class="btn btn-ghost btn-sm" id="stu-prev-page-btn">← Previous</button>
                            <span id="stu-page-indicator" style="font-size:0.86rem;font-weight:600;color:var(--royal-blue-900);">Page 1 of 1</span>
                            <button type="button" class="btn btn-ghost btn-sm" id="stu-next-page-btn">Next →</button>
                        </div>
                    </div>
                </div>
            </div>

            <!-- TAB 2: Register New Student -->
            <div class="students-panel" data-stu-panel="register" style="display:none;">
                <div class="glass-card">
                    <div class="card-header"><h3>➕ Register New Student</h3></div>
                    <div class="card-body">
                        <form id="stu-create-form" novalidate>
                            <div class="form-grid">
                                <div class="form-group">
                                    <label class="form-label" for="stu-new-first">First Name <span class="req">*</span></label>
                                    <input class="form-control" id="stu-new-first" name="firstName" maxlength="100" required placeholder="e.g. Grace">
                                </div>
                                <div class="form-group">
                                    <label class="form-label" for="stu-new-middle">Middle Name</label>
                                    <input class="form-control" id="stu-new-middle" name="middleName" maxlength="100" placeholder="Optional">
                                </div>
                                <div class="form-group">
                                    <label class="form-label" for="stu-new-last">Last Name <span class="req">*</span></label>
                                    <input class="form-control" id="stu-new-last" name="lastName" maxlength="100" required placeholder="e.g. Nankinga">
                                </div>
                                <div class="form-group">
                                    <label class="form-label" for="stu-new-adm">Admission Number (Optional — Auto-generated if blank)</label>
                                    <input class="form-control" id="stu-new-adm" name="admissionNumber" maxlength="80" placeholder="Leave blank for auto-ID">
                                </div>
                                <div class="form-group">
                                    <label class="form-label" for="stu-new-gender">Gender</label>
                                    <select class="form-control" id="stu-new-gender" name="gender">
                                        <option value="">Select gender...</option>
                                        <option value="Female">Female</option>
                                        <option value="Male">Male</option>
                                    </select>
                                </div>
                                <div class="form-group">
                                    <label class="form-label" for="stu-new-dob">Date of Birth</label>
                                    <input class="form-control" type="date" id="stu-new-dob" name="dateOfBirth">
                                </div>
                                <div class="form-group">
                                    <label class="form-label" for="stu-new-adm-date">Admission Date</label>
                                    <input class="form-control" type="date" id="stu-new-adm-date" name="admissionDate" value="${today}">
                                </div>
                                <div class="form-group">
                                    <label class="form-label" for="stu-new-email">Student Email</label>
                                    <input class="form-control" type="email" id="stu-new-email" name="email" placeholder="Optional">
                                </div>
                                <div class="form-group">
                                    <label class="form-label" for="stu-new-phone">Student Phone</label>
                                    <input class="form-control" id="stu-new-phone" name="phoneNumber" maxlength="30" placeholder="+256 7...">
                                </div>
                                <div class="form-group">
                                    <label class="form-label" for="stu-new-address">Residential Address</label>
                                    <input class="form-control" id="stu-new-address" name="address" placeholder="e.g. Kampala, Nakawa">
                                </div>
                                <div class="form-group">
                                    <label class="form-label" for="stu-new-gname">Guardian Full Name</label>
                                    <input class="form-control" id="stu-new-gname" name="guardianName" maxlength="150" placeholder="Parent / Guardian name">
                                </div>
                                <div class="form-group">
                                    <label class="form-label" for="stu-new-gphone">Guardian Phone</label>
                                    <input class="form-control" id="stu-new-gphone" name="guardianPhone" maxlength="30" placeholder="+256 700 ...">
                                </div>
                                <div class="form-group">
                                    <label class="form-label" for="stu-new-gemail">Guardian Email</label>
                                    <input class="form-control" type="email" id="stu-new-gemail" name="guardianEmail" placeholder="Optional">
                                </div>
                                <div class="form-group">
                                    <label class="form-label" for="stu-new-notes">Notes</label>
                                    <input class="form-control" id="stu-new-notes" name="notes" placeholder="Optional medical or academic notes">
                                </div>
                            </div>

                            <div class="students-info-note" style="margin-top:6px;">
                                <strong>Optional Immediate Class Enrollment:</strong> Select both an Academic Year and a Class below to enroll this student right upon registration, or leave blank to enroll later from their profile.
                            </div>

                            <div class="students-enroll-inline-grid">
                                <div class="form-group">
                                    <label class="form-label" for="stu-new-year">Academic Year (Optional)</label>
                                    <select class="form-control" id="stu-new-year" name="academicYearId">
                                        <option value="">Do not enroll yet</option>
                                    </select>
                                </div>
                                <div class="form-group">
                                    <label class="form-label" for="stu-new-unit">Class / Academic Unit (Optional)</label>
                                    <select class="form-control" id="stu-new-unit" name="academicUnitId">
                                        <option value="">Select class...</option>
                                    </select>
                                </div>
                                <div class="form-group">
                                    <label class="form-label" for="stu-new-roll">Roll Number (Optional)</label>
                                    <input class="form-control" id="stu-new-roll" name="rollNumber" maxlength="40" placeholder="e.g. 05">
                                </div>
                            </div>

                            <div class="form-actions">
                                <button type="submit" class="btn btn-success" id="stu-create-submit-btn">✔ Register Student</button>
                                <button type="reset" class="btn btn-ghost">Reset Form</button>
                            </div>
                        </form>
                    </div>
                </div>
            </div>

            <!-- TAB 3: Student Profile, Edit, Status & Enrollments -->
            <div class="students-panel" data-stu-panel="profile" style="display:none;">
                <div class="glass-card" style="margin-bottom:18px;">
                    <div class="card-header">
                        <h3>👤 Select Student to Manage</h3>
                        <span class="badge badge-info" id="stu-selected-adm-badge">No student selected</span>
                    </div>
                    <div class="card-body">
                        <div class="students-toolbar" style="margin-bottom:0;">
                            <select class="form-control" id="stu-profile-selector" style="max-width:420px;">
                                <option value="">Choose a student...</option>
                            </select>
                            <button type="button" class="btn btn-ghost btn-sm" id="stu-back-to-dir-btn">← Back to Directory</button>
                        </div>
                    </div>
                </div>

                <div id="stu-profile-empty" class="glass-card">
                    <div class="card-body">
                        <div class="empty-state">Select a student from the Directory or dropdown above to view their profile, edit details, change status, or manage class enrollments.</div>
                    </div>
                </div>

                <div id="stu-profile-content" style="display:none;">
                    <div class="grid-2" style="margin-bottom:18px;">
                        <div class="glass-card">
                            <div class="card-header">
                                <h3>📄 Student Profile Summary</h3>
                                <div id="stu-profile-status-badge"></div>
                            </div>
                            <div class="card-body" id="stu-profile-details-body"></div>
                        </div>

                        <div class="glass-card">
                            <div class="card-header"><h3>🔁 Change Student Status</h3></div>
                            <div class="card-body">
                                <form id="stu-status-form" novalidate>
                                    <div class="form-group">
                                        <label class="form-label" for="stu-status-select">Status (Supported Backend Values) <span class="req">*</span></label>
                                        <select class="form-control" id="stu-status-select" name="status" required>
                                            ${STUDENT_STATUSES.map((s) => `<option value="${s.value}">${escapeHtml(s.label)}</option>`).join("")}
                                        </select>
                                    </div>
                                    <div class="students-info-note">
                                        Supported statuses: <strong>Active</strong>, <strong>On Leave</strong>, <strong>Graduated</strong>, <strong>Transferred</strong>, and <strong>Inactive</strong>.
                                    </div>
                                    <button type="submit" class="btn btn-primary btn-block" id="stu-status-submit-btn">💾 Update Status</button>
                                </form>
                            </div>
                        </div>
                    </div>

                    <div class="glass-card" id="stu-photo-card" style="margin-bottom:18px;">
                        <div class="card-header">
                            <h3>📷 Student Photo</h3>
                            <span class="badge badge-info" id="stu-photo-status-badge">No photo</span>
                        </div>
                        <div class="card-body">
                            <div class="stu-photo-layout">
                                <div class="stu-photo-current" id="stu-photo-current-box"></div>
                                <form id="stu-photo-form" class="stu-photo-form" novalidate>
                                    <div class="form-group">
                                        <label class="form-label" for="stu-photo-file">Upload or Replace Photo (JPG, PNG, WebP — max 2 MB)</label>
                                        <input class="form-control" type="file" id="stu-photo-file" name="file" accept="image/png,image/jpeg,image/webp,.png,.jpg,.jpeg,.webp">
                                    </div>
                                    <div id="stu-photo-preview-wrap" class="stu-photo-preview-wrap" style="display:none;"></div>
                                    <div class="settings-form-actions" style="margin-top:10px;">
                                        <button type="submit" class="btn btn-primary btn-sm" id="stu-photo-upload-btn">📤 Save Student Photo</button>
                                        <button type="button" class="btn btn-outline btn-sm" id="stu-photo-cancel-btn">Cancel</button>
                                        <button type="button" class="btn btn-danger btn-sm" id="stu-photo-remove-btn" style="display:none;">🗑️ Remove Photo</button>
                                    </div>
                                </form>
                            </div>
                        </div>
                    </div>

                    <div id="stu-portal-account-card" style="margin-bottom:18px;"></div>
                <div id="stu-parent-links-card" style="margin-bottom:18px;"></div>

                    <div class="grid-2" style="margin-bottom:18px;">
                        <div class="glass-card">
                            <div class="card-header"><h3>✏️ Edit Student Details</h3></div>
                            <div class="card-body">
                                <form id="stu-edit-form" novalidate>
                                    <div class="form-grid">
                                        <div class="form-group">
                                            <label class="form-label" for="stu-edit-first">First Name <span class="req">*</span></label>
                                            <input class="form-control" id="stu-edit-first" name="firstName" maxlength="100" required>
                                        </div>
                                        <div class="form-group">
                                            <label class="form-label" for="stu-edit-middle">Middle Name</label>
                                            <input class="form-control" id="stu-edit-middle" name="middleName" maxlength="100">
                                        </div>
                                        <div class="form-group">
                                            <label class="form-label" for="stu-edit-last">Last Name <span class="req">*</span></label>
                                            <input class="form-control" id="stu-edit-last" name="lastName" maxlength="100" required>
                                        </div>
                                        <div class="form-group">
                                            <label class="form-label" for="stu-edit-gender">Gender</label>
                                            <select class="form-control" id="stu-edit-gender" name="gender">
                                                <option value="">Not specified</option>
                                                <option value="Female">Female</option>
                                                <option value="Male">Male</option>
                                            </select>
                                        </div>
                                        <div class="form-group">
                                            <label class="form-label" for="stu-edit-dob">Date of Birth</label>
                                            <input class="form-control" type="date" id="stu-edit-dob" name="dateOfBirth">
                                        </div>
                                        <div class="form-group">
                                            <label class="form-label" for="stu-edit-email">Student Email</label>
                                            <input class="form-control" type="email" id="stu-edit-email" name="email">
                                        </div>
                                        <div class="form-group">
                                            <label class="form-label" for="stu-edit-phone">Student Phone</label>
                                            <input class="form-control" id="stu-edit-phone" name="phoneNumber" maxlength="30">
                                        </div>
                                        <div class="form-group">
                                            <label class="form-label" for="stu-edit-address">Address</label>
                                            <input class="form-control" id="stu-edit-address" name="address">
                                        </div>
                                        <div class="form-group">
                                            <label class="form-label" for="stu-edit-gname">Guardian Name</label>
                                            <input class="form-control" id="stu-edit-gname" name="guardianName" maxlength="150">
                                        </div>
                                        <div class="form-group">
                                            <label class="form-label" for="stu-edit-gphone">Guardian Phone</label>
                                            <input class="form-control" id="stu-edit-gphone" name="guardianPhone" maxlength="30">
                                        </div>
                                        <div class="form-group">
                                            <label class="form-label" for="stu-edit-gemail">Guardian Email</label>
                                            <input class="form-control" type="email" id="stu-edit-gemail" name="guardianEmail">
                                        </div>
                                        <div class="form-group">
                                            <label class="form-label" for="stu-edit-notes">Notes</label>
                                            <input class="form-control" id="stu-edit-notes" name="notes">
                                        </div>
                                    </div>
                                    <button type="submit" class="btn btn-success btn-block" id="stu-edit-submit-btn">💾 Save Profile Changes</button>
                                </form>
                            </div>
                        </div>

                        <div class="glass-card">
                            <div class="card-header"><h3>🏫 Enroll in Class / Academic Year</h3></div>
                            <div class="card-body">
                                <form id="stu-enroll-form" novalidate>
                                    <div class="form-group">
                                        <label class="form-label" for="stu-enroll-year">Academic Year <span class="req">*</span></label>
                                        <select class="form-control" id="stu-enroll-year" name="academicYearId" required>
                                            <option value="">Select academic year...</option>
                                        </select>
                                    </div>
                                    <div id="stu-enroll-dup-warning" class="students-alert warning" style="display:none;margin-bottom:12px;"></div>
                                    <div class="form-group">
                                        <label class="form-label" for="stu-enroll-unit">Class / Academic Unit <span class="req">*</span></label>
                                        <select class="form-control" id="stu-enroll-unit" name="academicUnitId" required>
                                            <option value="">Select class...</option>
                                        </select>
                                    </div>
                                    <div class="form-grid">
                                        <div class="form-group">
                                            <label class="form-label" for="stu-enroll-roll">Roll Number</label>
                                            <input class="form-control" id="stu-enroll-roll" name="rollNumber" maxlength="40" placeholder="Optional">
                                        </div>
                                        <div class="form-group">
                                            <label class="form-label" for="stu-enroll-date">Enrollment Date</label>
                                            <input class="form-control" type="date" id="stu-enroll-date" name="enrollmentDate" value="${today}">
                                        </div>
                                    </div>
                                    <div class="students-info-note">
                                        Each student can hold one <strong>ACTIVE</strong> enrollment per academic year. Class-to-class transfer within the same academic year requires a dedicated backend transfer endpoint (not yet available in the API).
                                    </div>
                                    <button type="submit" class="btn btn-primary btn-block" id="stu-enroll-submit-btn">🏫 Enroll Student</button>
                                </form>
                            </div>
                        </div>
                    </div>

                    <div class="glass-card">
                        <div class="card-header">
                            <h3>📜 Enrollment History</h3>
                            <span class="badge badge-info" id="stu-enroll-history-badge">0 enrollments</span>
                        </div>
                        <div class="card-body">
                            <div id="stu-enroll-history-container">
                                <div class="empty-state">Loading enrollment history...</div>
                            </div>
                        </div>
                    </div>
                </div>
            </div>
        `,
        bind: (root) => bindStudentsView(root)
    };
}

function bindStudentsView(root) {
    const state = {
        students: [],
        studentMap: new Map(),
        enrollmentsByStudent: new Map(),
        years: [],
        yearMap: new Map(),
        units: [],
        unitMap: new Map(),
        page: 0,
        size: 50,
        totalElements: 0,
        totalPages: 1,
        selectedStudentId: null,
        selectedStudent: null,
        selectedEnrollments: [],
        searchTimer: null,
        photoBlobCache: new Map(),
        pendingPhotoPreviewUrl: null
    };

    const bannerArea = root.querySelector("#stu-banner-area");
    const refreshBtn = root.querySelector("#stu-refresh-btn");

    // KPIs
    const kpiTotal = root.querySelector("#stu-kpi-total");
    const kpiActive = root.querySelector("#stu-kpi-active");
    const kpiEnrolled = root.querySelector("#stu-kpi-enrolled");
    const kpiOther = root.querySelector("#stu-kpi-other");

    // Directory controls
    const dirCountBadge = root.querySelector("#stu-dir-count-badge");
    const searchInput = root.querySelector("#stu-search-input");
    const filterStatus = root.querySelector("#stu-filter-status");
    const filterYear = root.querySelector("#stu-filter-year");
    const filterClass = root.querySelector("#stu-filter-class");
    const pageSummary = root.querySelector("#stu-page-summary");
    const clearFiltersBtn = root.querySelector("#stu-clear-filters-btn");
    const gotoRegisterBtn = root.querySelector("#stu-goto-register-btn");
    const directoryTableContainer = root.querySelector("#stu-directory-table-container");
    const paginationBar = root.querySelector("#stu-pagination-bar");
    const prevPageBtn = root.querySelector("#stu-prev-page-btn");
    const nextPageBtn = root.querySelector("#stu-next-page-btn");
    const pageIndicator = root.querySelector("#stu-page-indicator");

    // Create student form
    const createForm = root.querySelector("#stu-create-form");
    const newYearSelect = root.querySelector("#stu-new-year");
    const newUnitSelect = root.querySelector("#stu-new-unit");
    const createSubmitBtn = root.querySelector("#stu-create-submit-btn");

    // Profile tab elements
    const profileSelector = root.querySelector("#stu-profile-selector");
    const selectedAdmBadge = root.querySelector("#stu-selected-adm-badge");
    const backToDirBtn = root.querySelector("#stu-back-to-dir-btn");
    const profileEmpty = root.querySelector("#stu-profile-empty");
    const profileContent = root.querySelector("#stu-profile-content");
    const profileStatusBadge = root.querySelector("#stu-profile-status-badge");
    const profileDetailsBody = root.querySelector("#stu-profile-details-body");
    const photoStatusBadge = root.querySelector("#stu-photo-status-badge");
    const photoCurrentBox = root.querySelector("#stu-photo-current-box");
    const photoForm = root.querySelector("#stu-photo-form");
    const photoFileInput = root.querySelector("#stu-photo-file");
    const photoPreviewWrap = root.querySelector("#stu-photo-preview-wrap");
    const photoUploadBtn = root.querySelector("#stu-photo-upload-btn");
    const photoCancelBtn = root.querySelector("#stu-photo-cancel-btn");
    const photoRemoveBtn = root.querySelector("#stu-photo-remove-btn");

    // Status form
    const statusForm = root.querySelector("#stu-status-form");
    const statusSelect = root.querySelector("#stu-status-select");
    const statusSubmitBtn = root.querySelector("#stu-status-submit-btn");

    // Edit form
    const editForm = root.querySelector("#stu-edit-form");
    const editSubmitBtn = root.querySelector("#stu-edit-submit-btn");

    // Enroll form & history
    const enrollForm = root.querySelector("#stu-enroll-form");
    const enrollYearSelect = root.querySelector("#stu-enroll-year");
    const enrollUnitSelect = root.querySelector("#stu-enroll-unit");
    const enrollDupWarning = root.querySelector("#stu-enroll-dup-warning");
    const enrollRollInput = root.querySelector("#stu-enroll-roll");
    const enrollDateInput = root.querySelector("#stu-enroll-date");
    const enrollSubmitBtn = root.querySelector("#stu-enroll-submit-btn");
    const enrollHistoryBadge = root.querySelector("#stu-enroll-history-badge");
    const enrollHistoryContainer = root.querySelector("#stu-enroll-history-container");

    function showBanner(type, message) {
        if (!message) {
            bannerArea.innerHTML = "";
            return;
        }
        bannerArea.innerHTML = `<div class="students-alert ${type}" role="alert">${escapeHtml(message)}</div>`;
    }

    function activateTab(tabName) {
        root.querySelectorAll("[data-stu-tab]").forEach((btn) => {
            const active = btn.dataset.stuTab === tabName;
            btn.classList.toggle("active", active);
            btn.setAttribute("aria-selected", active ? "true" : "false");
        });
        root.querySelectorAll("[data-stu-panel]").forEach((panel) => {
            panel.style.display = panel.dataset.stuPanel === tabName ? "" : "none";
        });
    }

    function yearLabel(yearId) {
        const y = state.yearMap.get(yearId);
        return y ? `${y.yearName} (${y.status})` : `Year (${String(yearId || "").slice(0, 8)}...)`;
    }

    function unitLabel(unitId) {
        const u = state.unitMap.get(unitId);
        return u ? formatUnitLabel(u) : `Class (${String(unitId || "").slice(0, 8)}...)`;
    }

    function getCurrentActiveEnrollment(studentId) {
        const list = state.enrollmentsByStudent.get(studentId) || [];
        return list.find((e) => e.enrollmentStatus === "ACTIVE") || list[0] || null;
    }

    function populateReferenceDropdowns() {
        const yearOpts = state.years.map((y) => `
            <option value="${escapeHtml(y.id)}">${escapeHtml(y.yearName)} (${escapeHtml(y.status)})</option>
        `).join("");
        const unitOpts = state.units.map((u) => `
            <option value="${escapeHtml(u.id)}">${escapeHtml(formatUnitLabel(u))}</option>
        `).join("");

        const prevFilterYear = filterYear.value;
        const prevFilterClass = filterClass.value;

        filterYear.innerHTML = `<option value="">All Academic Years</option>` + yearOpts;
        filterClass.innerHTML = `<option value="">All Classes</option>` + unitOpts;
        newYearSelect.innerHTML = `<option value="">Do not enroll yet</option>` + yearOpts;
        newUnitSelect.innerHTML = `<option value="">Select class...</option>` + unitOpts;
        enrollYearSelect.innerHTML = state.years.length === 0
            ? `<option value="">No academic years configured</option>`
            : yearOpts;
        enrollUnitSelect.innerHTML = state.units.length === 0
            ? `<option value="">No classes configured</option>`
            : unitOpts;

        if (prevFilterYear && state.yearMap.has(prevFilterYear)) filterYear.value = prevFilterYear;
        if (prevFilterClass && state.unitMap.has(prevFilterClass)) filterClass.value = prevFilterClass;

        const activeYear = state.years.find((y) => y.status === "ACTIVE") || state.years[0];
        if (activeYear && enrollYearSelect.options.length > 0) {
            enrollYearSelect.value = activeYear.id;
        }
    }

    function renderProfileSelector() {
        const prev = state.selectedStudentId || profileSelector.value;
        profileSelector.innerHTML = `<option value="">Choose a student...</option>` + state.students.map((s) => `
            <option value="${escapeHtml(s.id)}">${escapeHtml(s.admissionNumber)} — ${escapeHtml(fullName(s))} (${escapeHtml(s.status)})</option>
        `).join("");
        if (prev && state.studentMap.has(prev)) {
            profileSelector.value = prev;
        }
    }

    function renderKpis() {
        const activeCount = state.students.filter((s) => s.status === "ACTIVE").length;
        const otherCount = state.students.length - activeCount;
        let activeEnrollmentsCount = 0;
        state.students.forEach((s) => {
            const list = state.enrollmentsByStudent.get(s.id) || [];
            if (list.some((e) => e.enrollmentStatus === "ACTIVE")) {
                activeEnrollmentsCount++;
            }
        });

        kpiTotal.textContent = String(state.totalElements || state.students.length);
        kpiActive.textContent = String(activeCount);
        kpiEnrolled.textContent = String(activeEnrollmentsCount);
        kpiOther.textContent = String(otherCount);
    }

    function renderAvatarMarkup(student, sizeClass = "stu-avatar-sm") {
        const initials = getInitials(student?.firstName, student?.lastName, "ST");
        const cached = student?.profileImageKey ? state.photoBlobCache.get(student.id) : null;
        if (cached) {
            return `<img src="${cached}" alt="${escapeHtml(fullName(student))}" class="stu-avatar ${sizeClass}" data-stu-avatar-id="${escapeHtml(student.id)}">`;
        }
        return `<span class="stu-avatar stu-avatar-fallback ${sizeClass}" data-stu-avatar-id="${escapeHtml(student?.id || "")}" aria-hidden="true">${escapeHtml(initials)}</span>`;
    }

    async function hydrateVisibleStudentAvatars(students) {
        const targets = (students || []).filter((s) => s?.profileImageKey);
        await Promise.all(targets.map(async (s) => {
            if (!state.photoBlobCache.has(s.id)) {
                const url = await fetchAuthorizedBlobUrl(`/students/${encodeURIComponent(s.id)}/photo`);
                if (url) state.photoBlobCache.set(s.id, url);
            }
            const blobUrl = state.photoBlobCache.get(s.id);
            if (!blobUrl) return;
            root.querySelectorAll(`[data-stu-avatar-id="${CSS.escape(s.id)}"]`).forEach((el) => {
                if (el.tagName === "IMG") {
                    el.src = blobUrl;
                } else {
                    const img = document.createElement("img");
                    img.src = blobUrl;
                    img.alt = fullName(s);
                    img.className = el.className.replace("stu-avatar-fallback", "").trim();
                    img.dataset.stuAvatarId = s.id;
                    el.replaceWith(img);
                }
            });
        }));
    }

    function clearPendingPhotoPreview() {
        if (state.pendingPhotoPreviewUrl) {
            URL.revokeObjectURL(state.pendingPhotoPreviewUrl);
            state.pendingPhotoPreviewUrl = null;
        }
        photoPreviewWrap.style.display = "none";
        photoPreviewWrap.innerHTML = "";
        if (photoForm) photoForm.reset();
    }

    function renderStudentPhotoPanel(student) {
        clearPendingPhotoPreview();
        const hasPhoto = Boolean(student?.profileImageKey);
        photoStatusBadge.textContent = hasPhoto ? "Photo uploaded" : "Fallback avatar";
        photoRemoveBtn.style.display = hasPhoto ? "inline-flex" : "none";
        photoCurrentBox.innerHTML = `
            ${renderAvatarMarkup(student, "stu-avatar-lg")}
            <div style="font-size:0.78rem;color:var(--text-muted);margin-top:6px;text-align:center;">
                ${hasPhoto ? "Active student photo" : "No photo uploaded yet"}
            </div>
        `;
        if (hasPhoto) {
            hydrateVisibleStudentAvatars([student]);
        }
    }

    function renderDirectoryTable() {
        const yearFilterVal = filterYear.value;
        const classFilterVal = filterClass.value;

        const visible = state.students.filter((student) => {
            if (!yearFilterVal && !classFilterVal) return true;
            const enrolls = state.enrollmentsByStudent.get(student.id) || [];
            return enrolls.some((e) => {
                const matchYear = !yearFilterVal || e.academicYearId === yearFilterVal;
                const matchClass = !classFilterVal || e.academicUnitId === classFilterVal;
                return matchYear && matchClass;
            });
        });

        dirCountBadge.textContent = `${visible.length} ${visible.length === 1 ? "student" : "students"}`;
        const filterNote = (yearFilterVal || classFilterVal)
            ? `Filtered ${visible.length} of ${state.students.length} students on this page (Total in school matching search/status: ${state.totalElements})`
            : `Showing ${visible.length} of ${state.totalElements} registered students`;
        pageSummary.textContent = filterNote;

        if (state.totalPages > 1) {
            paginationBar.style.display = "flex";
            pageIndicator.textContent = `Page ${state.page + 1} of ${state.totalPages}`;
            prevPageBtn.disabled = state.page <= 0;
            nextPageBtn.disabled = state.page >= state.totalPages - 1;
        } else {
            paginationBar.style.display = "none";
        }

        if (visible.length === 0) {
            directoryTableContainer.innerHTML = `
                <div class="empty-state">
                    ${state.totalElements === 0 && !searchInput.value.trim() && !filterStatus.value
                        ? "No students registered in your school yet. Click \"Register New Student\" to add the first student."
                        : "No students match your current search or filter criteria."}
                </div>
            `;
            return;
        }

        directoryTableContainer.innerHTML = `
            <div class="table-responsive">
                <table class="data-table">
                    <thead>
                        <tr>
                            <th>Admission No.</th>
                            <th>Student Name</th>
                            <th>Gender</th>
                            <th>Current Class &amp; Year</th>
                            <th>Guardian</th>
                            <th>Status</th>
                            <th>Actions</th>
                        </tr>
                    </thead>
                    <tbody>
                        ${visible.map((s) => {
                            const currentEnroll = getCurrentActiveEnrollment(s.id);
                            const classCell = currentEnroll
                                ? `<div><strong>${escapeHtml(unitLabel(currentEnroll.academicUnitId))}</strong></div>
                                   <div style="font-size:0.78rem;color:var(--text-muted);">${escapeHtml(yearLabel(currentEnroll.academicYearId))}${currentEnroll.rollNumber ? ` • Roll #${escapeHtml(currentEnroll.rollNumber)}` : ""}</div>`
                                : `<span class="badge badge-warning">Not Enrolled</span>`;
                            const guardianCell = s.guardianName || s.guardianPhone
                                ? `<div>${escapeHtml(s.guardianName || "-")}</div><div style="font-size:0.78rem;color:var(--text-muted);">${escapeHtml(s.guardianPhone || "")}</div>`
                                : `<span style="color:var(--text-muted);">-</span>`;
                            return `
                                <tr>
                                    <td><strong>${escapeHtml(s.admissionNumber)}</strong></td>
                                    <td>
                                        <div class="stu-name-cell">
                                            ${renderAvatarMarkup(s, "stu-avatar-sm")}
                                            <div>
                                                <strong>${escapeHtml(fullName(s))}</strong>
                                                ${s.email ? `<div style="font-size:0.78rem;color:var(--text-muted);">${escapeHtml(s.email)}</div>` : ""}
                                            </div>
                                        </div>
                                    </td>
                                    <td>${escapeHtml(s.gender || "-")}</td>
                                    <td>${classCell}</td>
                                    <td>${guardianCell}</td>
                                    <td>
                                        ${studentStatusBadge(s.status)}
                                        ${s.portalAccountLinked ? `<div style="margin-top:4px;"><span class="badge badge-info">🔐 Portal Login</span></div>` : ""}
                                    </td>
                                    <td>
                                        <div class="students-row-actions">
                                            <button type="button" class="btn btn-primary btn-sm stu-open-profile-btn" data-student-id="${escapeHtml(s.id)}" data-focus="profile">👁️ Profile</button>
                                            <button type="button" class="btn btn-ghost btn-sm stu-open-profile-btn" data-student-id="${escapeHtml(s.id)}" data-focus="edit">✏️ Edit</button>
                                            <button type="button" class="btn btn-success btn-sm stu-open-profile-btn" data-student-id="${escapeHtml(s.id)}" data-focus="enroll">🏫 Enroll</button>
                                        </div>
                                    </td>
                                </tr>
                            `;
                        }).join("")}
                    </tbody>
                </table>
            </div>
        `;

        directoryTableContainer.querySelectorAll(".stu-open-profile-btn").forEach((btn) => {
            btn.addEventListener("click", async () => {
                const studentId = btn.dataset.studentId;
                const focusTarget = btn.dataset.focus;
                activateTab("profile");
                await loadStudentProfile(studentId);
                if (focusTarget === "edit") {
                    root.querySelector("#stu-edit-first")?.focus();
                } else if (focusTarget === "enroll") {
                    enrollUnitSelect?.focus();
                }
            });
        });

        hydrateVisibleStudentAvatars(visible);
    }

    function checkDuplicateEnrollmentGuard() {
        const selectedYearId = enrollYearSelect.value;
        if (!selectedYearId || !state.selectedStudent) {
            enrollDupWarning.style.display = "none";
            enrollSubmitBtn.disabled = !state.selectedStudent || state.years.length === 0 || state.units.length === 0;
            return;
        }
        const existingActive = state.selectedEnrollments.find(
            (e) => e.academicYearId === selectedYearId && e.enrollmentStatus === "ACTIVE"
        );
        if (existingActive) {
            enrollDupWarning.style.display = "block";
            enrollDupWarning.textContent = `This student already has an ACTIVE enrollment in ${unitLabel(existingActive.academicUnitId)} for ${yearLabel(selectedYearId)}. Duplicate active enrollments in the same academic year are blocked.`;
            enrollSubmitBtn.disabled = true;
        } else {
            enrollDupWarning.style.display = "none";
            enrollSubmitBtn.disabled = state.units.length === 0;
        }
    }

    function renderSelectedStudentProfile() {
        const s = state.selectedStudent;
        if (!s) {
            selectedAdmBadge.textContent = "No student selected";
            profileEmpty.style.display = "block";
            profileContent.style.display = "none";
            return;
        }

        selectedAdmBadge.textContent = `${s.admissionNumber} — ${fullName(s)}`;
        profileEmpty.style.display = "none";
        profileContent.style.display = "block";
        profileStatusBadge.innerHTML = studentStatusBadge(s.status);

        const activeEnroll = state.selectedEnrollments.find((e) => e.enrollmentStatus === "ACTIVE") || state.selectedEnrollments[0] || null;
        const currentClassDisplay = activeEnroll
            ? `${unitLabel(activeEnroll.academicUnitId)} — ${yearLabel(activeEnroll.academicYearId)}${activeEnroll.rollNumber ? ` (Roll #${activeEnroll.rollNumber})` : ""}`
            : "Not currently enrolled in any class";

        profileDetailsBody.innerHTML = `
            <div class="stu-profile-header-strip">
                ${renderAvatarMarkup(s, "stu-avatar-lg")}
                <div>
                    <div style="font-size:1.05rem;font-weight:800;color:var(--royal-blue-900);">${escapeHtml(fullName(s))}</div>
                    <div style="font-size:0.84rem;color:var(--text-muted);">${escapeHtml(s.admissionNumber)} &bull; ${escapeHtml(currentClassDisplay)}</div>
                </div>
            </div>
            <div class="students-detail-grid">
                <div><strong>Full Name:</strong><br>${escapeHtml(fullName(s))}</div>
                <div><strong>Admission No.:</strong><br>${escapeHtml(s.admissionNumber)}</div>
                <div><strong>Gender:</strong><br>${escapeHtml(s.gender || "-")}</div>
                <div><strong>Date of Birth:</strong><br>${escapeHtml(s.dateOfBirth || "-")}</div>
                <div><strong>Admission Date:</strong><br>${escapeHtml(s.admissionDate || "-")}</div>
                <div><strong>Email / Phone:</strong><br>${escapeHtml([s.email, s.phoneNumber].filter(Boolean).join(" • ") || "-")}</div>
                <div class="full-width"><strong>Current Class:</strong><br>${escapeHtml(currentClassDisplay)}</div>
                <div><strong>Guardian:</strong><br>${escapeHtml(s.guardianName || "-")}</div>
                <div><strong>Guardian Contact:</strong><br>${escapeHtml([s.guardianPhone, s.guardianEmail].filter(Boolean).join(" • ") || "-")}</div>
                <div class="full-width"><strong>Address:</strong><br>${escapeHtml(s.address || "-")}</div>
                ${s.notes ? `<div class="full-width"><strong>Notes:</strong><br>${escapeHtml(s.notes)}</div>` : ""}
            </div>
        `;

        // Sync status selector
        statusSelect.value = s.status;

        // Populate edit form
        root.querySelector("#stu-edit-first").value = s.firstName || "";
        root.querySelector("#stu-edit-middle").value = s.middleName || "";
        root.querySelector("#stu-edit-last").value = s.lastName || "";
        root.querySelector("#stu-edit-gender").value = s.gender || "";
        root.querySelector("#stu-edit-dob").value = s.dateOfBirth || "";
        root.querySelector("#stu-edit-email").value = s.email || "";
        root.querySelector("#stu-edit-phone").value = s.phoneNumber || "";
        root.querySelector("#stu-edit-address").value = s.address || "";
        root.querySelector("#stu-edit-gname").value = s.guardianName || "";
        root.querySelector("#stu-edit-gphone").value = s.guardianPhone || "";
        root.querySelector("#stu-edit-gemail").value = s.guardianEmail || "";
        root.querySelector("#stu-edit-notes").value = s.notes || "";

        // Enrollment history table
        enrollHistoryBadge.textContent = `${state.selectedEnrollments.length} ${state.selectedEnrollments.length === 1 ? "enrollment" : "enrollments"}`;
        if (state.selectedEnrollments.length === 0) {
            enrollHistoryContainer.innerHTML = `<div class="empty-state">No class enrollments recorded yet for ${escapeHtml(fullName(s))}. Use the enrollment form above to enroll this student into a class.</div>`;
        } else {
            enrollHistoryContainer.innerHTML = `
                <div class="table-responsive">
                    <table class="data-table">
                        <thead>
                            <tr>
                                <th>Academic Year</th>
                                <th>Class / Academic Unit</th>
                                <th>Roll No.</th>
                                <th>Enrollment Date</th>
                                <th>Status</th>
                            </tr>
                        </thead>
                        <tbody>
                            ${state.selectedEnrollments.map((e) => `
                                <tr>
                                    <td><strong>${escapeHtml(yearLabel(e.academicYearId))}</strong></td>
                                    <td>${escapeHtml(unitLabel(e.academicUnitId))}</td>
                                    <td>${escapeHtml(e.rollNumber || "-")}</td>
                                    <td>${escapeHtml(e.enrollmentDate || "-")}</td>
                                    <td>${enrollmentStatusBadge(e.enrollmentStatus)}</td>
                                </tr>
                            `).join("")}
                        </tbody>
                    </table>
                </div>
            `;
        }

        checkDuplicateEnrollmentGuard();
        renderStudentPhotoPanel(s);

        mountPortalAccountPanel({
            container: root.querySelector("#stu-portal-account-card"),
            entityType: "student",
            entityId: s.id,
            displayName: fullName(s),
            defaultUsername: s.admissionNumber,
            defaultEmail: s.email,
            onAccountChanged: () => loadStudentsPage(state.page)
        });

        mountParentLinkPanel({
            container: root.querySelector("#stu-parent-links-card"),
            student: s
        });
    }

    async function loadStudentProfile(studentId) {
        if (!studentId) {
            state.selectedStudentId = null;
            state.selectedStudent = null;
            state.selectedEnrollments = [];
            renderSelectedStudentProfile();
            return;
        }
        state.selectedStudentId = studentId;
        profileSelector.value = studentId;
        enrollHistoryContainer.innerHTML = `<div class="empty-state">Loading student profile &amp; enrollments...</div>`;
        try {
            const [stuRes, enrRes] = await Promise.all([
                apiRequest(`/students/${encodeURIComponent(studentId)}`),
                apiRequest(`/students/${encodeURIComponent(studentId)}/enrollments`)
            ]);
            state.selectedStudent = stuRes.data;
            state.selectedEnrollments = enrRes.data || [];
            state.studentMap.set(studentId, state.selectedStudent);
            state.enrollmentsByStudent.set(studentId, state.selectedEnrollments);
            renderSelectedStudentProfile();
        } catch (err) {
            showBanner("error", `Failed to load student profile: ${err.message}`);
            showToast(err.message, "error");
        }
    }

    async function loadStudentsPage(targetPage = state.page) {
        directoryTableContainer.innerHTML = `<div class="empty-state">Loading students...</div>`;
        const params = new URLSearchParams();
        params.set("page", String(Math.max(0, targetPage)));
        params.set("size", String(state.size));
        const q = (searchInput.value || "").trim();
        if (q) params.set("search", q);
        if (filterStatus.value) params.set("status", filterStatus.value);

        const res = await apiRequest(`/students?${params.toString()}`);
        const pageData = res.data || {};
        const pagination = pageData.pagination || {};
        state.students = pageData.items || [];
        state.page = pagination.page ?? pageData.page ?? 0;
        state.size = pagination.size ?? state.size;
        state.totalElements = pagination.totalElements ?? pageData.totalElements ?? state.students.length;
        state.totalPages = Math.max(1, pagination.totalPages ?? pageData.totalPages ?? 1);

        state.studentMap.clear();
        state.students.forEach((s) => state.studentMap.set(s.id, s));

        // Fetch enrollments for each loaded student so class/year filter and current class display are live
        await Promise.all(state.students.map(async (s) => {
            try {
                const enrRes = await apiRequest(`/students/${encodeURIComponent(s.id)}/enrollments`);
                state.enrollmentsByStudent.set(s.id, enrRes.data || []);
            } catch {
                state.enrollmentsByStudent.set(s.id, []);
            }
        }));

        renderKpis();
        renderProfileSelector();
        renderDirectoryTable();
    }

    async function bootstrapData() {
        showBanner("", "");
        refreshBtn.disabled = true;
        refreshBtn.textContent = "⏳ Loading...";
        try {
            const [yearsRes, unitsRes] = await Promise.all([
                apiRequest("/academic-years"),
                apiRequest("/academic-units")
            ]);
            state.years = yearsRes.data || [];
            state.yearMap.clear();
            state.years.forEach((y) => state.yearMap.set(y.id, y));

            state.units = unitsRes.data || [];
            state.unitMap.clear();
            state.units.forEach((u) => state.unitMap.set(u.id, u));

            populateReferenceDropdowns();
            await loadStudentsPage(state.page);
            if (state.selectedStudentId && state.studentMap.has(state.selectedStudentId)) {
                await loadStudentProfile(state.selectedStudentId);
            }
        } catch (err) {
            showBanner("error", `Failed to load student data: ${err.message}`);
            directoryTableContainer.innerHTML = `<div class="empty-state">Unable to load students from backend.</div>`;
        } finally {
            refreshBtn.disabled = false;
            refreshBtn.textContent = "🔄 Refresh All";
        }
    }

    // Create Student Handler
    createForm.addEventListener("submit", async (e) => {
        e.preventDefault();
        const fd = new FormData(createForm);
        const raw = Object.fromEntries(fd.entries());
        const firstName = (raw.firstName || "").trim();
        const lastName = (raw.lastName || "").trim();
        const email = (raw.email || "").trim();
        const guardianEmail = (raw.guardianEmail || "").trim();

        if (!firstName || !lastName) {
            showBanner("error", "First Name and Last Name are required.");
            return;
        }
        if (!isValidEmailOrEmpty(email)) {
            showBanner("error", "Please enter a valid Student Email address.");
            return;
        }
        if (!isValidEmailOrEmpty(guardianEmail)) {
            showBanner("error", "Please enter a valid Guardian Email address.");
            return;
        }
        if ((raw.academicYearId && !raw.academicUnitId) || (!raw.academicYearId && raw.academicUnitId)) {
            showBanner("error", "To enroll immediately on registration, select both an Academic Year and a Class (or leave both blank).");
            return;
        }

        const payload = {
            admissionNumber: (raw.admissionNumber || "").trim() || null,
            firstName,
            middleName: (raw.middleName || "").trim() || null,
            lastName,
            dateOfBirth: raw.dateOfBirth || null,
            gender: raw.gender || null,
            email: email || null,
            phoneNumber: (raw.phoneNumber || "").trim() || null,
            address: (raw.address || "").trim() || null,
            guardianName: (raw.guardianName || "").trim() || null,
            guardianPhone: (raw.guardianPhone || "").trim() || null,
            guardianEmail: guardianEmail || null,
            admissionDate: raw.admissionDate || null,
            notes: (raw.notes || "").trim() || null,
            academicYearId: raw.academicYearId || null,
            academicUnitId: raw.academicUnitId || null,
            rollNumber: (raw.rollNumber || "").trim() || null
        };

        createSubmitBtn.disabled = true;
        createSubmitBtn.textContent = "⏳ Registering...";
        try {
            const res = await apiRequest("/students", {
                method: "POST",
                body: JSON.stringify(payload)
            });
            const created = res.data;
            createForm.reset();
            root.querySelector("#stu-new-adm-date").value = todayIsoDate();
            showBanner("success", `Student ${fullName(created)} registered with Admission No. ${created.admissionNumber}.`);
            showToast(`Registered ${created.admissionNumber}!`, "success");
            await loadStudentsPage(0);
            activateTab("profile");
            await loadStudentProfile(created.id);
        } catch (err) {
            showBanner("error", `Failed to register student: ${err.message}`);
            showToast(err.message, "error");
        } finally {
            createSubmitBtn.disabled = false;
            createSubmitBtn.textContent = "✔ Register Student";
        }
    });

    // Edit Student Handler
    editForm.addEventListener("submit", async (e) => {
        e.preventDefault();
        if (!state.selectedStudentId) return;
        const fd = new FormData(editForm);
        const raw = Object.fromEntries(fd.entries());
        const firstName = (raw.firstName || "").trim();
        const lastName = (raw.lastName || "").trim();
        const email = (raw.email || "").trim();
        const guardianEmail = (raw.guardianEmail || "").trim();

        if (!firstName || !lastName) {
            showBanner("error", "First Name and Last Name cannot be empty.");
            return;
        }
        if (!isValidEmailOrEmpty(email) || !isValidEmailOrEmpty(guardianEmail)) {
            showBanner("error", "Please enter valid email addresses.");
            return;
        }

        editSubmitBtn.disabled = true;
        editSubmitBtn.textContent = "⏳ Saving...";
        try {
            const res = await apiRequest(`/students/${encodeURIComponent(state.selectedStudentId)}`, {
                method: "PATCH",
                body: JSON.stringify({
                    firstName,
                    middleName: (raw.middleName || "").trim(),
                    lastName,
                    dateOfBirth: raw.dateOfBirth || null,
                    gender: raw.gender || "",
                    email,
                    phoneNumber: (raw.phoneNumber || "").trim(),
                    address: (raw.address || "").trim(),
                    guardianName: (raw.guardianName || "").trim(),
                    guardianPhone: (raw.guardianPhone || "").trim(),
                    guardianEmail,
                    notes: (raw.notes || "").trim()
                })
            });
            state.selectedStudent = res.data;
            showBanner("success", `Updated profile for ${fullName(res.data)} (${res.data.admissionNumber}).`);
            showToast("Student profile updated!", "success");
            await loadStudentsPage(state.page);
            renderSelectedStudentProfile();
        } catch (err) {
            showBanner("error", `Failed to update student: ${err.message}`);
            showToast(err.message, "error");
        } finally {
            editSubmitBtn.disabled = false;
            editSubmitBtn.textContent = "💾 Save Profile Changes";
        }
    });

    // Change Status Handler
    statusForm.addEventListener("submit", async (e) => {
        e.preventDefault();
        if (!state.selectedStudentId) return;
        const newStatus = statusSelect.value;
        if (!newStatus) return;

        statusSubmitBtn.disabled = true;
        statusSubmitBtn.textContent = "⏳ Updating...";
        try {
            const res = await apiRequest(`/students/${encodeURIComponent(state.selectedStudentId)}/status`, {
                method: "PATCH",
                body: JSON.stringify({ status: newStatus })
            });
            state.selectedStudent = res.data;
            showBanner("success", `Status for ${fullName(res.data)} updated to ${res.data.status}.`);
            showToast(`Status changed to ${res.data.status}!`, "success");
            await loadStudentsPage(state.page);
            renderSelectedStudentProfile();
        } catch (err) {
            showBanner("error", `Failed to change student status: ${err.message}`);
            showToast(err.message, "error");
        } finally {
            statusSubmitBtn.disabled = false;
            statusSubmitBtn.textContent = "💾 Update Status";
        }
    });

    // Enroll Student Handler
    enrollYearSelect.addEventListener("change", () => checkDuplicateEnrollmentGuard());
    enrollForm.addEventListener("submit", async (e) => {
        e.preventDefault();
        if (!state.selectedStudentId) return;
        const academicYearId = enrollYearSelect.value;
        const academicUnitId = enrollUnitSelect.value;

        if (!academicYearId || !academicUnitId) {
            showBanner("error", "Please select both an Academic Year and a Class.");
            return;
        }

        const alreadyEnrolled = state.selectedEnrollments.some(
            (en) => en.academicYearId === academicYearId && en.enrollmentStatus === "ACTIVE"
        );
        if (alreadyEnrolled) {
            showBanner("error", "This student already has an active enrollment for the selected academic year.");
            return;
        }

        enrollSubmitBtn.disabled = true;
        enrollSubmitBtn.textContent = "⏳ Enrolling...";
        try {
            await apiRequest("/enrollments", {
                method: "POST",
                body: JSON.stringify({
                    studentId: state.selectedStudentId,
                    academicYearId,
                    academicUnitId,
                    rollNumber: (enrollRollInput.value || "").trim() || null,
                    enrollmentDate: enrollDateInput.value || null
                })
            });
            enrollRollInput.value = "";
            showBanner("success", `${fullName(state.selectedStudent)} enrolled into ${unitLabel(academicUnitId)} (${yearLabel(academicYearId)}).`);
            showToast("Student enrolled successfully!", "success");
            await loadStudentsPage(state.page);
            await loadStudentProfile(state.selectedStudentId);
        } catch (err) {
            showBanner("error", `Enrollment failed: ${err.message}`);
            showToast(err.message, "error");
        } finally {
            enrollSubmitBtn.disabled = false;
            enrollSubmitBtn.textContent = "🏫 Enroll Student";
            checkDuplicateEnrollmentGuard();
        }
    });

    // Student Photo Preview, Upload / Replace & Remove (Phase 2)
    photoFileInput.addEventListener("change", () => {
        if (state.pendingPhotoPreviewUrl) {
            URL.revokeObjectURL(state.pendingPhotoPreviewUrl);
            state.pendingPhotoPreviewUrl = null;
        }
        const file = photoFileInput.files?.[0];
        if (!file) {
            photoPreviewWrap.style.display = "none";
            photoPreviewWrap.innerHTML = "";
            return;
        }
        const err = validatePhotoFile(file, MAX_AVATAR_BYTES);
        if (err) {
            showBanner("error", err);
            photoPreviewWrap.style.display = "none";
            photoPreviewWrap.innerHTML = "";
            return;
        }
        showBanner("", "");
        state.pendingPhotoPreviewUrl = URL.createObjectURL(file);
        photoPreviewWrap.style.display = "flex";
        photoPreviewWrap.innerHTML = `
            <img src="${state.pendingPhotoPreviewUrl}" alt="New student photo preview" class="stu-avatar stu-avatar-lg">
            <div>
                <div style="font-weight:700;font-size:0.84rem;color:var(--royal-blue-900);">Ready to upload</div>
                <div style="font-size:0.78rem;color:var(--text-muted);">${escapeHtml(file.name)} (${escapeHtml(formatFileSize(file.size))})</div>
            </div>
        `;
    });

    photoCancelBtn.addEventListener("click", () => {
        clearPendingPhotoPreview();
        showBanner("", "");
    });

    photoForm.addEventListener("submit", async (e) => {
        e.preventDefault();
        if (!state.selectedStudentId) return;
        const file = photoFileInput.files?.[0];
        const validationErr = validatePhotoFile(file, MAX_AVATAR_BYTES);
        if (validationErr) {
            showBanner("error", validationErr);
            return;
        }
        const fd = new FormData();
        fd.append("file", file);

        photoUploadBtn.disabled = true;
        photoUploadBtn.textContent = "⏳ Uploading...";
        try {
            const res = await apiRequest(`/students/${encodeURIComponent(state.selectedStudentId)}/photo`, {
                method: "POST",
                body: fd
            });
            const prevCached = state.photoBlobCache.get(state.selectedStudentId);
            if (prevCached) {
                URL.revokeObjectURL(prevCached);
                state.photoBlobCache.delete(state.selectedStudentId);
            }
            state.selectedStudent = res.data;
            state.studentMap.set(state.selectedStudentId, res.data);
            clearPendingPhotoPreview();
            showBanner("success", `Photo updated for ${fullName(res.data)}.`);
            showToast("Student photo saved!", "success");
            renderSelectedStudentProfile();
            await loadStudentsPage(state.page);
        } catch (err) {
            showBanner("error", `Student photo upload failed: ${err.message}`);
            showToast(err.message, "error");
        } finally {
            photoUploadBtn.disabled = false;
            photoUploadBtn.textContent = "📤 Save Student Photo";
        }
    });

    photoRemoveBtn.addEventListener("click", async () => {
        if (!state.selectedStudentId || !state.selectedStudent) return;
        if (!confirm(`Remove the profile photo for ${fullName(state.selectedStudent)}?`)) {
            return;
        }
        photoRemoveBtn.disabled = true;
        photoRemoveBtn.textContent = "⏳ Removing...";
        try {
            const res = await apiRequest(`/students/${encodeURIComponent(state.selectedStudentId)}/photo`, {
                method: "DELETE"
            });
            const prevCached = state.photoBlobCache.get(state.selectedStudentId);
            if (prevCached) {
                URL.revokeObjectURL(prevCached);
                state.photoBlobCache.delete(state.selectedStudentId);
            }
            state.selectedStudent = res.data;
            state.studentMap.set(state.selectedStudentId, res.data);
            showBanner("success", `Photo removed for ${fullName(res.data)}.`);
            showToast("Student photo removed!", "success");
            renderSelectedStudentProfile();
            await loadStudentsPage(state.page);
        } catch (err) {
            showBanner("error", `Failed to remove photo: ${err.message}`);
            showToast(err.message, "error");
        } finally {
            photoRemoveBtn.disabled = false;
            photoRemoveBtn.textContent = "🗑️ Remove Photo";
        }
    });

    // Tab switching & navigation
    root.querySelectorAll("[data-stu-tab]").forEach((btn) => {
        btn.addEventListener("click", () => activateTab(btn.dataset.stuTab));
    });
    gotoRegisterBtn.addEventListener("click", () => activateTab("register"));
    backToDirBtn.addEventListener("click", () => activateTab("directory"));
    profileSelector.addEventListener("change", () => loadStudentProfile(profileSelector.value));

    // Search & filter listeners
    searchInput.addEventListener("input", () => {
        clearTimeout(state.searchTimer);
        state.searchTimer = setTimeout(() => {
            loadStudentsPage(0).catch((err) => showBanner("error", err.message));
        }, 280);
    });
    filterStatus.addEventListener("change", () => {
        loadStudentsPage(0).catch((err) => showBanner("error", err.message));
    });
    filterYear.addEventListener("change", () => renderDirectoryTable());
    filterClass.addEventListener("change", () => renderDirectoryTable());

    clearFiltersBtn.addEventListener("click", () => {
        searchInput.value = "";
        filterStatus.value = "";
        filterYear.value = "";
        filterClass.value = "";
        loadStudentsPage(0).catch((err) => showBanner("error", err.message));
    });

    prevPageBtn.addEventListener("click", () => {
        if (state.page > 0) loadStudentsPage(state.page - 1).catch((err) => showBanner("error", err.message));
    });
    nextPageBtn.addEventListener("click", () => {
        if (state.page < state.totalPages - 1) loadStudentsPage(state.page + 1).catch((err) => showBanner("error", err.message));
    });

    refreshBtn.addEventListener("click", () => bootstrapData());

    bootstrapData();
}
