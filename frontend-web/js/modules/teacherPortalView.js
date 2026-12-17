import { apiRequest } from "../core/apiClient.js";
import { authStore } from "../core/authStore.js";
import { escapeHtml } from "../components/modal.js";
import { showToast } from "../components/toast.js";
import { getInitials } from "../core/mediaHelper.js";
import { mountSelfAvatarCard } from "../components/selfAvatarCard.js";
import { renderChangePasswordCard, bindChangePasswordForm } from "../components/changePasswordCard.js";

const ATTENDANCE_STATUSES = [
    { value: "PRESENT", label: "Present" },
    { value: "ABSENT", label: "Absent" },
    { value: "LATE", label: "Late" },
    { value: "EXCUSED", label: "Excused" }
];

const SESSION_TYPES = [
    { value: "CLASS", label: "Class Register" },
    { value: "SUBJECT", label: "Subject Lesson" },
    { value: "PRACTICAL", label: "Practical Session" },
    { value: "MORNING", label: "Morning Roll Call" },
    { value: "AFTERNOON", label: "Afternoon Roll Call" }
];

function todayIsoDate() {
    const now = new Date();
    const y = now.getFullYear();
    const m = String(now.getMonth() + 1).padStart(2, "0");
    const d = String(now.getDate()).padStart(2, "0");
    return `${y}-${m}-${d}`;
}

function formatDateTime(iso) {
    if (!iso) return "-";
    try {
        const dt = new Date(iso);
        if (Number.isNaN(dt.getTime())) return iso;
        return dt.toLocaleString(undefined, {
            year: "numeric",
            month: "short",
            day: "2-digit",
            hour: "2-digit",
            minute: "2-digit"
        });
    } catch {
        return iso;
    }
}

function formatUnitLabel(item) {
    if (!item) return "Assigned Class";
    const stream = item.streamName ? ` (${item.streamName})` : "";
    return `${item.unitCode} — ${item.unitName}${stream}`;
}

function attendanceStatusBadge(status) {
    switch (status) {
        case "PRESENT":
            return `<span class="badge badge-success">Present</span>`;
        case "LATE":
            return `<span class="badge badge-warning">Late</span>`;
        case "EXCUSED":
            return `<span class="badge badge-info">Excused</span>`;
        default:
            return `<span class="badge badge-danger">Absent</span>`;
    }
}

function resultStatusBadge(status) {
    switch (status) {
        case "PUBLISHED":
            return `<span class="badge badge-success">Published</span>`;
        case "APPROVED":
            return `<span class="badge badge-info">Approved</span>`;
        default:
            return `<span class="badge badge-warning">Calculated</span>`;
    }
}

/**
 * Live Teacher Portal Module.
 * Scoped strictly to the signed-in teacher's JWT-derived identity and assigned classes/subjects:
 *  - GET  /api/v1/portal/teacher/me
 *  - POST /api/v1/portal/teacher/me/attendance/sessions
 *  - POST /api/v1/portal/teacher/me/attendance/sessions/{sessionId}/records
 *  - GET  /api/v1/portal/teacher/me/attendance/sessions/{sessionId}
 *  - POST /api/v1/portal/teacher/me/marks
 */
export async function renderTeacherPortal(initialTab = "classes") {
    const user = authStore.getUser();
    const school = user?.institution || { name: "Your School", district: "", countryCode: "UG" };
    const safeTab = ["classes", "attendance", "marks", "profile"].includes(initialTab) ? initialTab : "classes";

    if (authStore.isDemoMode() || !authStore.getAccessToken()) {
        return {
            html: `
                <section class="hero-banner">
                    <div>
                        <h2>Teacher Portal — ${escapeHtml(user?.firstName || "")} ${escapeHtml(user?.lastName || "")}</h2>
                        <p class="hero-motto">"Teach • Inspire • Transform"</p>
                    </div>
                </section>
                <div class="glass-card">
                    <div class="card-header"><h3>Live Backend Login Required</h3></div>
                    <div class="card-body">
                        <div class="portal-alert warning" role="alert">
                            Sign in with a live Teacher account connected to the Spring Boot backend to view your assigned classes, record attendance, and enter student marks.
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
                    <h2 id="tp-hero-title">Teacher Portal — ${escapeHtml(user?.firstName || "")} ${escapeHtml(user?.lastName || "")}</h2>
                    <p id="tp-hero-sub">${escapeHtml(school.name)} &bull; Strictly scoped to your assigned classes &amp; subjects.</p>
                </div>
                <button type="button" class="btn btn-ghost" id="tp-refresh-btn">🔄 Refresh</button>
            </section>

            <section class="kpi-grid" aria-live="polite">
                <div class="kpi-card blue"><div class="kpi-icon">🏛️</div><div><div class="kpi-value" id="tp-kpi-classes">0</div><div class="kpi-label">Assigned Classes</div></div></div>
                <div class="kpi-card purple"><div class="kpi-icon">📚</div><div><div class="kpi-value" id="tp-kpi-subjects">0</div><div class="kpi-label">Assigned Subjects</div></div></div>
                <div class="kpi-card green"><div class="kpi-icon">🎓</div><div><div class="kpi-value" id="tp-kpi-students">0</div><div class="kpi-label">Students in My Classes</div></div></div>
                <div class="kpi-card orange"><div class="kpi-icon">✅</div><div><div class="kpi-value" id="tp-kpi-sessions">0</div><div class="kpi-label">Attendance Sessions</div></div></div>
            </section>

            <div id="tp-banner-area"></div>

            <div class="portal-tabs" role="tablist" aria-label="Teacher Portal Sections">
                <button type="button" class="portal-tab ${safeTab === "classes" ? "active" : ""}" data-tp-tab="classes" role="tab" aria-selected="${safeTab === "classes"}">🏛️ Assigned Classes &amp; Subjects</button>
                <button type="button" class="portal-tab ${safeTab === "attendance" ? "active" : ""}" data-tp-tab="attendance" role="tab" aria-selected="${safeTab === "attendance"}">✅ Attendance Register &amp; History</button>
                <button type="button" class="portal-tab ${safeTab === "marks" ? "active" : ""}" data-tp-tab="marks" role="tab" aria-selected="${safeTab === "marks"}">📊 Marks Entry &amp; Performance</button>
                <button type="button" class="portal-tab ${safeTab === "profile" ? "active" : ""}" data-tp-tab="profile" role="tab" aria-selected="${safeTab === "profile"}">👤 My Profile</button>
            </div>

            <!-- TAB 1: ASSIGNED CLASSES & SUBJECTS -->
            <div class="portal-panel" data-tp-panel="classes" ${safeTab === "classes" ? "" : "hidden"}>
                <div class="glass-card">
                    <div class="card-header">
                        <h3>📋 My Teaching Assignments</h3>
                        <span class="badge badge-info" id="tp-assign-badge">Loading...</span>
                    </div>
                    <div class="card-body" id="tp-assignments-container">
                        <div class="empty-state">Loading your teaching assignments...</div>
                    </div>
                </div>

                <div class="glass-card">
                    <div class="card-header">
                        <h3>🎓 Students in My Assigned Classes</h3>
                        <div class="portal-inline-filter">
                            <select class="form-control" id="tp-roster-unit-filter" aria-label="Filter roster by class">
                                <option value="">All Assigned Classes</option>
                            </select>
                        </div>
                    </div>
                    <div class="card-body" id="tp-roster-container">
                        <div class="empty-state">Loading class roster...</div>
                    </div>
                </div>
            </div>

            <!-- TAB 2: ATTENDANCE ENTRY & HISTORY -->
            <div class="portal-panel" data-tp-panel="attendance" ${safeTab === "attendance" ? "" : "hidden"}>
                <div class="glass-card">
                    <div class="card-header">
                        <h3>✅ Record Attendance (Assigned Classes Only)</h3>
                        <span class="badge badge-info" id="tp-att-status-badge">Ready</span>
                    </div>
                    <div class="card-body">
                        <div class="portal-selector-grid">
                            <div class="form-group">
                                <label class="form-label" for="tp-att-unit">Assigned Class <span class="req">*</span></label>
                                <select class="form-control" id="tp-att-unit" required>
                                    <option value="">Loading classes...</option>
                                </select>
                            </div>
                            <div class="form-group">
                                <label class="form-label" for="tp-att-subject">Assigned Subject (Optional)</label>
                                <select class="form-control" id="tp-att-subject">
                                    <option value="">General Class Register</option>
                                </select>
                            </div>
                            <div class="form-group">
                                <label class="form-label" for="tp-att-period">Academic Period</label>
                                <select class="form-control" id="tp-att-period">
                                    <option value="">Current Term / None</option>
                                </select>
                            </div>
                            <div class="form-group">
                                <label class="form-label" for="tp-att-date">Attendance Date <span class="req">*</span></label>
                                <input type="date" class="form-control" id="tp-att-date" value="${todayIsoDate()}" required>
                            </div>
                            <div class="form-group">
                                <label class="form-label" for="tp-att-type">Session Type</label>
                                <select class="form-control" id="tp-att-type">
                                    ${SESSION_TYPES.map((t) => `<option value="${t.value}">${escapeHtml(t.label)}</option>`).join("")}
                                </select>
                            </div>
                        </div>

                        <div class="portal-toolbar">
                            <div class="portal-toolbar-actions">
                                <button type="button" class="btn btn-ghost btn-sm" id="tp-att-all-present">✓ Mark All Present</button>
                                <button type="button" class="btn btn-primary" id="tp-att-save-btn">💾 Save Attendance</button>
                            </div>
                            <span class="portal-muted" id="tp-att-roster-count">0 students in register</span>
                        </div>

                        <div id="tp-att-register-container">
                            <div class="empty-state">Select an assigned class to load its student register.</div>
                        </div>
                    </div>
                </div>

                <div class="glass-card">
                    <div class="card-header">
                        <h3>📅 Attendance History (My Assigned Classes)</h3>
                        <span class="badge badge-info" id="tp-att-history-badge">0 sessions</span>
                    </div>
                    <div class="card-body" id="tp-att-history-container">
                        <div class="empty-state">Loading attendance history...</div>
                    </div>
                </div>

                <div class="glass-card" id="tp-att-detail-card" hidden>
                    <div class="card-header">
                        <h3 id="tp-att-detail-title">Session Attendance Details</h3>
                        <button type="button" class="btn btn-ghost btn-sm" id="tp-att-detail-close">✕ Close</button>
                    </div>
                    <div class="card-body" id="tp-att-detail-body"></div>
                </div>
            </div>

            <!-- TAB 3: MARKS ENTRY & CLASS PERFORMANCE -->
            <div class="portal-panel" data-tp-panel="marks" ${safeTab === "marks" ? "" : "hidden"}>
                <div class="glass-card">
                    <div class="card-header">
                        <h3>✍️ Enter Student Marks (Assigned Classes &amp; Subjects)</h3>
                        <span class="badge badge-info" id="tp-marks-status-badge">Ready</span>
                    </div>
                    <div class="card-body">
                        <div class="portal-selector-grid">
                            <div class="form-group">
                                <label class="form-label" for="tp-marks-assignment">Class &amp; Subject <span class="req">*</span></label>
                                <select class="form-control" id="tp-marks-assignment" required>
                                    <option value="">Loading assignments...</option>
                                </select>
                            </div>
                            <div class="form-group">
                                <label class="form-label" for="tp-marks-period">Academic Period <span class="req">*</span></label>
                                <select class="form-control" id="tp-marks-period" required>
                                    <option value="">Loading periods...</option>
                                </select>
                            </div>
                            <div class="form-group">
                                <label class="form-label" for="tp-marks-component">Assessment Component <span class="req">*</span></label>
                                <select class="form-control" id="tp-marks-component" required>
                                    <option value="">Select class &amp; subject first...</option>
                                </select>
                            </div>
                            <div class="form-group">
                                <label class="form-label" for="tp-marks-exam">Linked Examination (Optional)</label>
                                <select class="form-control" id="tp-marks-exam">
                                    <option value="">None / Coursework</option>
                                </select>
                            </div>
                        </div>

                        <div id="tp-marks-info-note" class="portal-info-note" hidden></div>

                        <div class="portal-toolbar">
                            <div class="portal-toolbar-actions">
                                <button type="button" class="btn btn-primary" id="tp-marks-save-btn">💾 Save Entered Marks</button>
                            </div>
                            <span class="portal-muted" id="tp-marks-meta">Select an assessment component to enter marks.</span>
                        </div>

                        <div id="tp-marks-table-container">
                            <div class="empty-state">Select an assigned class/subject and assessment component above.</div>
                        </div>
                    </div>
                </div>

                <div class="glass-card">
                    <div class="card-header">
                        <h3>📈 Class Performance &amp; Calculated Results</h3>
                        <span class="badge badge-info" id="tp-perf-badge">0 results</span>
                    </div>
                    <div class="card-body">
                        <div class="portal-selector-grid" style="margin-bottom:var(--space-4);">
                            <div class="form-group">
                                <label class="form-label" for="tp-perf-unit">Filter Class</label>
                                <select class="form-control" id="tp-perf-unit">
                                    <option value="">All Assigned Classes</option>
                                </select>
                            </div>
                            <div class="form-group">
                                <label class="form-label" for="tp-perf-subject">Filter Subject</label>
                                <select class="form-control" id="tp-perf-subject">
                                    <option value="">All Assigned Subjects</option>
                                </select>
                            </div>
                            <div class="form-group">
                                <label class="form-label" for="tp-perf-period">Filter Period</label>
                                <select class="form-control" id="tp-perf-period">
                                    <option value="">All Periods</option>
                                </select>
                            </div>
                        </div>

                        <div class="portal-mini-stats" id="tp-perf-stats"></div>

                        <div id="tp-perf-container">
                            <div class="empty-state">Loading class performance...</div>
                        </div>
                    </div>
                </div>
            </div>

            <!-- TAB 4: MY PROFILE -->
            <div class="portal-panel" data-tp-panel="profile" ${safeTab === "profile" ? "" : "hidden"}>
                <div class="grid-2" id="tp-profile-container">
                    <div class="glass-card"><div class="card-header"><h3>👤 Teacher Profile</h3></div><div class="card-body"><div class="empty-state">Loading profile...</div></div></div>
                </div>
            </div>
        `,
        bind: (root) => {
            initTeacherPortalController(root, safeTab);
        }
    };
}

function initTeacherPortalController(root, initialTab) {
    const state = {
        activeTab: initialTab,
        overview: null,
        isBusy: false,
        attendanceMarks: new Map(), // studentId -> { status, remarks }
        marksDraft: new Map()       // enrollmentId -> { marks, remarks }
    };

    const bannerArea = root.querySelector("#tp-banner-area");
    const refreshBtn = root.querySelector("#tp-refresh-btn");
    const tabs = Array.from(root.querySelectorAll("[data-tp-tab]"));
    const panels = Array.from(root.querySelectorAll("[data-tp-panel]"));

    const kpiClasses = root.querySelector("#tp-kpi-classes");
    const kpiSubjects = root.querySelector("#tp-kpi-subjects");
    const kpiStudents = root.querySelector("#tp-kpi-students");
    const kpiSessions = root.querySelector("#tp-kpi-sessions");

    const assignBadge = root.querySelector("#tp-assign-badge");
    const assignmentsContainer = root.querySelector("#tp-assignments-container");
    const rosterUnitFilter = root.querySelector("#tp-roster-unit-filter");
    const rosterContainer = root.querySelector("#tp-roster-container");

    const attUnitSelect = root.querySelector("#tp-att-unit");
    const attSubjectSelect = root.querySelector("#tp-att-subject");
    const attPeriodSelect = root.querySelector("#tp-att-period");
    const attDateInput = root.querySelector("#tp-att-date");
    const attTypeSelect = root.querySelector("#tp-att-type");
    const attAllPresentBtn = root.querySelector("#tp-att-all-present");
    const attSaveBtn = root.querySelector("#tp-att-save-btn");
    const attStatusBadge = root.querySelector("#tp-att-status-badge");
    const attRosterCount = root.querySelector("#tp-att-roster-count");
    const attRegisterContainer = root.querySelector("#tp-att-register-container");
    const attHistoryBadge = root.querySelector("#tp-att-history-badge");
    const attHistoryContainer = root.querySelector("#tp-att-history-container");
    const attDetailCard = root.querySelector("#tp-att-detail-card");
    const attDetailTitle = root.querySelector("#tp-att-detail-title");
    const attDetailBody = root.querySelector("#tp-att-detail-body");
    const attDetailClose = root.querySelector("#tp-att-detail-close");

    const marksAssignmentSelect = root.querySelector("#tp-marks-assignment");
    const marksPeriodSelect = root.querySelector("#tp-marks-period");
    const marksComponentSelect = root.querySelector("#tp-marks-component");
    const marksExamSelect = root.querySelector("#tp-marks-exam");
    const marksInfoNote = root.querySelector("#tp-marks-info-note");
    const marksSaveBtn = root.querySelector("#tp-marks-save-btn");
    const marksStatusBadge = root.querySelector("#tp-marks-status-badge");
    const marksMeta = root.querySelector("#tp-marks-meta");
    const marksTableContainer = root.querySelector("#tp-marks-table-container");

    const perfUnitSelect = root.querySelector("#tp-perf-unit");
    const perfSubjectSelect = root.querySelector("#tp-perf-subject");
    const perfPeriodSelect = root.querySelector("#tp-perf-period");
    const perfBadge = root.querySelector("#tp-perf-badge");
    const perfStats = root.querySelector("#tp-perf-stats");
    const perfContainer = root.querySelector("#tp-perf-container");

    const profileContainer = root.querySelector("#tp-profile-container");

    function showBanner(type, message) {
        if (!message) {
            bannerArea.innerHTML = "";
            return;
        }
        bannerArea.innerHTML = `<div class="portal-alert ${escapeHtml(type)}" role="alert">${escapeHtml(message)}</div>`;
    }

    function switchTab(tabName) {
        state.activeTab = tabName;
        tabs.forEach((btn) => {
            const active = btn.dataset.tpTab === tabName;
            btn.classList.toggle("active", active);
            btn.setAttribute("aria-selected", String(active));
        });
        panels.forEach((panel) => {
            panel.hidden = panel.dataset.tpPanel !== tabName;
        });
    }

    function getActiveAssignments() {
        return (state.overview?.assignments || []).filter((a) => a.status === "ACTIVE");
    }

    function getDistinctAssignedUnits() {
        const map = new Map();
        getActiveAssignments().forEach((a) => {
            if (!map.has(a.academicUnitId)) {
                map.set(a.academicUnitId, {
                    id: a.academicUnitId,
                    label: formatUnitLabel(a)
                });
            }
        });
        return Array.from(map.values());
    }

    function getDistinctAssignedSubjects() {
        const map = new Map();
        getActiveAssignments().forEach((a) => {
            if (!map.has(a.subjectId)) {
                map.set(a.subjectId, {
                    id: a.subjectId,
                    label: `${a.subjectCode} — ${a.subjectName}`
                });
            }
        });
        return Array.from(map.values());
    }

    function renderKpisAndHeader() {
        const d = state.overview;
        if (!d) return;
        const t = d.teacher;
        const heroTitle = root.querySelector("#tp-hero-title");
        const heroSub = root.querySelector("#tp-hero-sub");
        if (heroTitle && t) {
            heroTitle.textContent = `Teacher Portal — ${t.firstName} ${t.lastName}`;
        }
        if (heroSub && t) {
            const school = authStore.getUser()?.institution?.name || "Your School";
            heroSub.textContent = `${school} • Staff ID: ${t.staffNumber || "-"} • ${t.department || "Teaching Staff"}`;
        }

        const uniqueUnits = getDistinctAssignedUnits();
        const uniqueSubjects = getDistinctAssignedSubjects();
        const uniqueStudents = new Set((d.students || []).map((s) => s.studentId));

        kpiClasses.textContent = String(uniqueUnits.length);
        kpiSubjects.textContent = String(uniqueSubjects.length);
        kpiStudents.textContent = String(uniqueStudents.size);
        kpiSessions.textContent = String((d.attendanceSessions || []).length);
    }

    function renderAssignmentsAndRoster() {
        const d = state.overview;
        const allAssignments = d?.assignments || [];
        const activeCount = allAssignments.filter((a) => a.status === "ACTIVE").length;
        assignBadge.textContent = `${activeCount} active / ${allAssignments.length} total`;

        if (allAssignments.length === 0) {
            assignmentsContainer.innerHTML = `<div class="empty-state">No classes or subjects have been assigned to you yet. Ask your School Administrator to create a teaching assignment.</div>`;
        } else {
            assignmentsContainer.innerHTML = `
                <div class="table-wrap">
                    <table class="data-table">
                        <thead>
                            <tr>
                                <th>Class / Unit</th>
                                <th>Subject</th>
                                <th>Academic Year</th>
                                <th>Period</th>
                                <th>Enrolled Students</th>
                                <th>Status</th>
                                <th>Quick Actions</th>
                            </tr>
                        </thead>
                        <tbody>
                            ${allAssignments.map((a) => `
                                <tr>
                                    <td><strong>${escapeHtml(formatUnitLabel(a))}</strong></td>
                                    <td>${escapeHtml(a.subjectCode)} — ${escapeHtml(a.subjectName)}</td>
                                    <td>${escapeHtml(a.yearName || "-")}</td>
                                    <td>${escapeHtml(a.periodName || "All Periods")}</td>
                                    <td><span class="badge badge-info">${a.enrolledStudentCount}</span></td>
                                    <td><span class="badge ${a.status === "ACTIVE" ? "badge-success" : "badge-warning"}">${escapeHtml(a.status)}</span></td>
                                    <td>
                                        ${a.status === "ACTIVE" ? `
                                            <div class="portal-row-actions">
                                                <button type="button" class="btn btn-ghost btn-sm" data-quick-att-unit="${escapeHtml(a.academicUnitId)}" data-quick-att-sub="${escapeHtml(a.subjectId)}">✅ Attendance</button>
                                                <button type="button" class="btn btn-primary btn-sm" data-quick-marks-assign="${escapeHtml(a.id)}">📊 Marks</button>
                                            </div>
                                        ` : `<span class="portal-muted">Historical</span>`}
                                    </td>
                                </tr>
                            `).join("")}
                        </tbody>
                    </table>
                </div>
            `;

            assignmentsContainer.querySelectorAll("[data-quick-att-unit]").forEach((btn) => {
                btn.addEventListener("click", () => {
                    attUnitSelect.value = btn.dataset.quickAttUnit;
                    syncAttendanceSubjectsForUnit();
                    attSubjectSelect.value = btn.dataset.quickAttSub || "";
                    renderAttendanceRegister();
                    switchTab("attendance");
                });
            });

            assignmentsContainer.querySelectorAll("[data-quick-marks-assign]").forEach((btn) => {
                btn.addEventListener("click", () => {
                    marksAssignmentSelect.value = btn.dataset.quickMarksAssign;
                    syncMarksComponentsAndExams();
                    renderMarksEntryTable();
                    switchTab("marks");
                });
            });
        }

        const units = getDistinctAssignedUnits();
        const currentFilter = rosterUnitFilter.value;
        rosterUnitFilter.innerHTML = `<option value="">All Assigned Classes (${units.length})</option>` +
            units.map((u) => `<option value="${escapeHtml(u.id)}">${escapeHtml(u.label)}</option>`).join("");
        if (currentFilter && units.some((u) => u.id === currentFilter)) {
            rosterUnitFilter.value = currentFilter;
        }
        renderRosterTable();
    }

    function renderRosterTable() {
        const d = state.overview;
        const unitId = rosterUnitFilter.value;
        const unitLabelMap = new Map(getDistinctAssignedUnits().map((u) => [u.id, u.label]));
        const list = (d?.students || []).filter((s) => !unitId || s.academicUnitId === unitId);

        if (list.length === 0) {
            rosterContainer.innerHTML = `<div class="empty-state">No actively enrolled students found for the selected assigned class.</div>`;
            return;
        }

        rosterContainer.innerHTML = `
            <div class="table-wrap">
                <table class="data-table">
                    <thead>
                        <tr>
                            <th>Admission No</th>
                            <th>Student Name</th>
                            <th>Class</th>
                            <th>Roll No</th>
                            <th>Status</th>
                        </tr>
                    </thead>
                    <tbody>
                        ${list.map((s) => `
                            <tr>
                                <td><strong>${escapeHtml(s.admissionNumber)}</strong></td>
                                <td>${escapeHtml(s.firstName)} ${escapeHtml(s.lastName)}</td>
                                <td>${escapeHtml(unitLabelMap.get(s.academicUnitId) || "-")}</td>
                                <td>${escapeHtml(s.rollNumber || "-")}</td>
                                <td><span class="badge badge-success">${escapeHtml(s.studentStatus || "ACTIVE")}</span></td>
                            </tr>
                        `).join("")}
                    </tbody>
                </table>
            </div>
        `;
    }

    function populateAttendanceSelectors() {
        const d = state.overview;
        const units = getDistinctAssignedUnits();
        const prevUnit = attUnitSelect.value;
        if (units.length === 0) {
            attUnitSelect.innerHTML = `<option value="">No assigned classes</option>`;
        } else {
            attUnitSelect.innerHTML = units.map((u, idx) =>
                `<option value="${escapeHtml(u.id)}" ${idx === 0 ? "selected" : ""}>${escapeHtml(u.label)}</option>`
            ).join("");
            if (prevUnit && units.some((u) => u.id === prevUnit)) {
                attUnitSelect.value = prevUnit;
            }
        }

        const periods = d?.academicPeriods || [];
        const activePeriod = periods.find((p) => p.status === "ACTIVE") || periods[0];
        const prevPeriod = attPeriodSelect.value;
        attPeriodSelect.innerHTML = `<option value="">General / Current Term</option>` +
            periods.map((p) => `<option value="${escapeHtml(p.id)}" ${activePeriod && p.id === activePeriod.id ? "selected" : ""}>${escapeHtml(p.periodName)} (${escapeHtml(p.status)})</option>`).join("");
        if (prevPeriod && periods.some((p) => p.id === prevPeriod)) {
            attPeriodSelect.value = prevPeriod;
        }

        syncAttendanceSubjectsForUnit();
        renderAttendanceRegister();
        renderAttendanceHistory();
    }

    function syncAttendanceSubjectsForUnit() {
        const unitId = attUnitSelect.value;
        const unitAssignments = getActiveAssignments().filter((a) => a.academicUnitId === unitId);
        const prevSub = attSubjectSelect.value;
        attSubjectSelect.innerHTML = `<option value="">Daily Class Register</option>` +
            unitAssignments.map((a) => `<option value="${escapeHtml(a.subjectId)}">${escapeHtml(a.subjectCode)} — ${escapeHtml(a.subjectName)}</option>`).join("");
        if (prevSub && unitAssignments.some((a) => a.subjectId === prevSub)) {
            attSubjectSelect.value = prevSub;
        }
    }

    function renderAttendanceRegister() {
        const unitId = attUnitSelect.value;
        const students = (state.overview?.students || []).filter((s) => s.academicUnitId === unitId);
        attRosterCount.textContent = `${students.length} student${students.length === 1 ? "" : "s"} in register`;
        attSaveBtn.disabled = !unitId || students.length === 0 || state.isBusy;

        if (!unitId || students.length === 0) {
            attRegisterContainer.innerHTML = `<div class="empty-state">No students are currently enrolled in this assigned class.</div>`;
            return;
        }

        students.forEach((s) => {
            if (!state.attendanceMarks.has(s.studentId)) {
                state.attendanceMarks.set(s.studentId, { status: "PRESENT", remarks: "" });
            }
        });

        attRegisterContainer.innerHTML = `
            <div class="table-wrap">
                <table class="data-table">
                    <thead>
                        <tr>
                            <th>Admission No</th>
                            <th>Student Name</th>
                            <th>Roll No</th>
                            <th>Attendance Status</th>
                            <th>Remarks (Optional)</th>
                        </tr>
                    </thead>
                    <tbody>
                        ${students.map((s) => {
                            const entry = state.attendanceMarks.get(s.studentId) || { status: "PRESENT", remarks: "" };
                            return `
                                <tr data-att-student-row="${escapeHtml(s.studentId)}">
                                    <td><strong>${escapeHtml(s.admissionNumber)}</strong></td>
                                    <td>${escapeHtml(s.firstName)} ${escapeHtml(s.lastName)}</td>
                                    <td>${escapeHtml(s.rollNumber || "-")}</td>
                                    <td>
                                        <div class="portal-att-pills" role="radiogroup" aria-label="Attendance for ${escapeHtml(s.firstName)} ${escapeHtml(s.lastName)}">
                                            ${ATTENDANCE_STATUSES.map((st) => `
                                                <button type="button"
                                                    class="portal-att-pill ${st.value.toLowerCase()} ${entry.status === st.value ? "active" : ""}"
                                                    data-att-student="${escapeHtml(s.studentId)}"
                                                    data-att-val="${st.value}">
                                                    ${escapeHtml(st.label)}
                                                </button>
                                            `).join("")}
                                        </div>
                                    </td>
                                    <td>
                                        <input type="text" class="form-control form-control-sm"
                                            data-att-remark="${escapeHtml(s.studentId)}"
                                            value="${escapeHtml(entry.remarks || "")}"
                                            maxlength="200"
                                            placeholder="Optional note...">
                                    </td>
                                </tr>
                            `;
                        }).join("")}
                    </tbody>
                </table>
            </div>
        `;

        attRegisterContainer.querySelectorAll("[data-att-student]").forEach((btn) => {
            btn.addEventListener("click", () => {
                const sid = btn.dataset.attStudent;
                const val = btn.dataset.attVal;
                const cur = state.attendanceMarks.get(sid) || { status: "PRESENT", remarks: "" };
                cur.status = val;
                state.attendanceMarks.set(sid, cur);

                const row = attRegisterContainer.querySelector(`[data-att-student-row="${CSS.escape(sid)}"]`);
                if (row) {
                    row.querySelectorAll("[data-att-student]").forEach((p) => {
                        p.classList.toggle("active", p.dataset.attVal === val);
                    });
                }
            });
        });

        attRegisterContainer.querySelectorAll("[data-att-remark]").forEach((input) => {
            input.addEventListener("input", () => {
                const sid = input.dataset.attRemark;
                const cur = state.attendanceMarks.get(sid) || { status: "PRESENT", remarks: "" };
                cur.remarks = input.value;
                state.attendanceMarks.set(sid, cur);
            });
        });
    }

    async function handleSaveAttendance() {
        const unitId = attUnitSelect.value;
        const sessionDate = attDateInput.value;
        if (!unitId) {
            showBanner("error", "Please select an assigned class first.");
            return;
        }
        if (!sessionDate) {
            showBanner("error", "Please select an attendance date.");
            return;
        }

        const students = (state.overview?.students || []).filter((s) => s.academicUnitId === unitId);
        if (students.length === 0) {
            showBanner("error", "No enrolled students found for this class.");
            return;
        }

        const entries = students.map((s) => {
            const cur = state.attendanceMarks.get(s.studentId) || { status: "PRESENT", remarks: "" };
            return {
                studentId: s.studentId,
                status: cur.status,
                remarks: cur.remarks ? cur.remarks.trim() : null
            };
        });

        state.isBusy = true;
        attSaveBtn.disabled = true;
        attSaveBtn.textContent = "⏳ Saving Attendance...";
        attStatusBadge.textContent = "Saving...";
        showBanner("info", "Saving attendance register...");

        try {
            const sessionRes = await apiRequest("/portal/teacher/me/attendance/sessions", {
                method: "POST",
                body: JSON.stringify({
                    academicUnitId: unitId,
                    academicPeriodId: attPeriodSelect.value || null,
                    subjectId: attSubjectSelect.value || null,
                    sessionDate,
                    sessionType: attTypeSelect.value || "CLASS"
                })
            });

            const sessionId = sessionRes?.data?.id;
            if (!sessionId) {
                throw new Error("Attendance session was created without a session ID.");
            }

            await apiRequest(`/portal/teacher/me/attendance/sessions/${encodeURIComponent(sessionId)}/records`, {
                method: "POST",
                body: JSON.stringify({
                    entries,
                    markSessionCompleted: true
                })
            });

            showBanner("success", `Attendance saved for ${entries.length} student(s) on ${sessionDate}.`);
            showToast("Attendance saved successfully!", "success");
            await loadOverview();
        } catch (err) {
            showBanner("error", `Could not save attendance: ${err.message}`);
            showToast(err.message, "error");
            attStatusBadge.textContent = "Error";
        } finally {
            state.isBusy = false;
            attSaveBtn.disabled = false;
            attSaveBtn.textContent = "💾 Save Attendance";
        }
    }

    function renderAttendanceHistory() {
        const sessions = state.overview?.attendanceSessions || [];
        attHistoryBadge.textContent = `${sessions.length} session${sessions.length === 1 ? "" : "s"}`;

        if (sessions.length === 0) {
            attHistoryContainer.innerHTML = `<div class="empty-state">No attendance sessions recorded yet for your assigned classes.</div>`;
            return;
        }

        attHistoryContainer.innerHTML = `
            <div class="table-wrap">
                <table class="data-table">
                    <thead>
                        <tr>
                            <th>Date</th>
                            <th>Class</th>
                            <th>Subject / Type</th>
                            <th>Total</th>
                            <th>Present</th>
                            <th>Absent</th>
                            <th>Late</th>
                            <th>Excused</th>
                            <th>Rate</th>
                            <th>Action</th>
                        </tr>
                    </thead>
                    <tbody>
                        ${sessions.map((s) => `
                            <tr>
                                <td><strong>${escapeHtml(s.sessionDate || "-")}</strong></td>
                                <td>${escapeHtml(s.unitLabel || "-")}</td>
                                <td>${escapeHtml(s.subjectLabel || s.sessionType)}</td>
                                <td>${s.totalStudents}</td>
                                <td><span class="badge badge-success">${s.presentCount}</span></td>
                                <td><span class="badge badge-danger">${s.absentCount}</span></td>
                                <td><span class="badge badge-warning">${s.lateCount}</span></td>
                                <td><span class="badge badge-info">${s.excusedCount}</span></td>
                                <td><strong>${Number(s.attendancePercentage || 0).toFixed(1)}%</strong></td>
                                <td><button type="button" class="btn btn-ghost btn-sm" data-view-session="${escapeHtml(s.id)}">👁️ View</button></td>
                            </tr>
                        `).join("")}
                    </tbody>
                </table>
            </div>
        `;

        attHistoryContainer.querySelectorAll("[data-view-session]").forEach((btn) => {
            btn.addEventListener("click", () => viewSessionDetail(btn.dataset.viewSession));
        });
    }

    async function viewSessionDetail(sessionId) {
        const sessionMeta = (state.overview?.attendanceSessions || []).find((s) => s.id === sessionId);
        attDetailCard.hidden = false;
        attDetailTitle.textContent = sessionMeta
            ? `Session Details — ${sessionMeta.unitLabel} (${sessionMeta.sessionDate})`
            : "Session Attendance Details";
        attDetailBody.innerHTML = `<div class="empty-state">Loading session records...</div>`;

        try {
            const res = await apiRequest(`/portal/teacher/me/attendance/sessions/${encodeURIComponent(sessionId)}`);
            const summary = res?.data;
            const studentLookup = new Map((state.overview?.students || []).map((s) => [s.studentId, s]));
            const recs = summary?.records || [];

            if (recs.length === 0) {
                attDetailBody.innerHTML = `<div class="empty-state">No individual attendance records saved for this session.</div>`;
                return;
            }

            attDetailBody.innerHTML = `
                <div class="table-wrap">
                    <table class="data-table">
                        <thead>
                            <tr>
                                <th>Admission No</th>
                                <th>Student</th>
                                <th>Status</th>
                                <th>Remarks</th>
                                <th>Recorded At</th>
                            </tr>
                        </thead>
                        <tbody>
                            ${recs.map((r) => {
                                const st = studentLookup.get(r.studentId);
                                return `
                                    <tr>
                                        <td><strong>${escapeHtml(st?.admissionNumber || "-")}</strong></td>
                                        <td>${escapeHtml(st ? `${st.firstName} ${st.lastName}` : "Former / Unenrolled Student")}</td>
                                        <td>${attendanceStatusBadge(r.status)}</td>
                                        <td>${escapeHtml(r.remarks || "-")}</td>
                                        <td>${escapeHtml(formatDateTime(r.recordedAt))}</td>
                                    </tr>
                                `;
                            }).join("")}
                        </tbody>
                    </table>
                </div>
            `;
            attDetailCard.scrollIntoView({ behavior: "smooth", block: "nearest" });
        } catch (err) {
            attDetailBody.innerHTML = `<div class="portal-alert error">${escapeHtml(err.message)}</div>`;
        }
    }

    function populateMarksAndPerformanceSelectors() {
        const d = state.overview;
        const activeAssignments = getActiveAssignments();
        const prevAssign = marksAssignmentSelect.value;

        if (activeAssignments.length === 0) {
            marksAssignmentSelect.innerHTML = `<option value="">No active teaching assignments</option>`;
        } else {
            marksAssignmentSelect.innerHTML = activeAssignments.map((a, idx) =>
                `<option value="${escapeHtml(a.id)}" ${idx === 0 ? "selected" : ""}>${escapeHtml(formatUnitLabel(a))} — ${escapeHtml(a.subjectCode)} ${escapeHtml(a.subjectName)}</option>`
            ).join("");
            if (prevAssign && activeAssignments.some((a) => a.id === prevAssign)) {
                marksAssignmentSelect.value = prevAssign;
            }
        }

        const periods = d?.academicPeriods || [];
        const activePeriod = periods.find((p) => p.status === "ACTIVE") || periods[0];
        const prevPeriod = marksPeriodSelect.value;
        if (periods.length === 0) {
            marksPeriodSelect.innerHTML = `<option value="">No academic periods configured</option>`;
        } else {
            marksPeriodSelect.innerHTML = periods.map((p) =>
                `<option value="${escapeHtml(p.id)}" ${activePeriod && p.id === activePeriod.id ? "selected" : ""}>${escapeHtml(p.periodName)} (${escapeHtml(p.status)})</option>`
            ).join("");
            if (prevPeriod && periods.some((p) => p.id === prevPeriod)) {
                marksPeriodSelect.value = prevPeriod;
            }
        }

        // Performance filters
        const units = getDistinctAssignedUnits();
        const subjects = getDistinctAssignedSubjects();
        const prevPerfUnit = perfUnitSelect.value;
        const prevPerfSub = perfSubjectSelect.value;
        const prevPerfPer = perfPeriodSelect.value;

        perfUnitSelect.innerHTML = `<option value="">All Assigned Classes</option>` +
            units.map((u) => `<option value="${escapeHtml(u.id)}">${escapeHtml(u.label)}</option>`).join("");
        perfSubjectSelect.innerHTML = `<option value="">All Assigned Subjects</option>` +
            subjects.map((s) => `<option value="${escapeHtml(s.id)}">${escapeHtml(s.label)}</option>`).join("");
        perfPeriodSelect.innerHTML = `<option value="">All Periods</option>` +
            periods.map((p) => `<option value="${escapeHtml(p.id)}">${escapeHtml(p.periodName)}</option>`).join("");

        if (prevPerfUnit) perfUnitSelect.value = prevPerfUnit;
        if (prevPerfSub) perfSubjectSelect.value = prevPerfSub;
        if (prevPerfPer) perfPeriodSelect.value = prevPerfPer;

        syncMarksComponentsAndExams();
        renderMarksEntryTable();
        renderPerformanceTable();
    }

    function getSelectedMarksAssignment() {
        const id = marksAssignmentSelect.value;
        return getActiveAssignments().find((a) => a.id === id) || null;
    }

    function syncMarksComponentsAndExams() {
        const assign = getSelectedMarksAssignment();
        const periodId = marksPeriodSelect.value;
        const d = state.overview;

        const matchingComponents = assign
            ? (d?.assessmentComponents || []).filter((c) =>
                c.subjectId === assign.subjectId && (!periodId || c.academicPeriodId === periodId))
            : [];

        const prevComp = marksComponentSelect.value;
        if (matchingComponents.length === 0) {
            marksComponentSelect.innerHTML = `<option value="">No assessment components configured for this subject/period</option>`;
        } else {
            marksComponentSelect.innerHTML = matchingComponents.map((c, idx) =>
                `<option value="${escapeHtml(c.id)}" ${idx === 0 ? "selected" : ""}>${escapeHtml(c.componentName)} (Max ${escapeHtml(String(c.maximumMarks))}, Weight ${escapeHtml(String(c.weightingPercentage))}%)</option>`
            ).join("");
            if (prevComp && matchingComponents.some((c) => c.id === prevComp)) {
                marksComponentSelect.value = prevComp;
            }
        }

        const matchingExams = assign
            ? (d?.examinations || []).filter((ex) =>
                ex.subjectId === assign.subjectId
                && (!ex.academicUnitId || ex.academicUnitId === assign.academicUnitId)
                && (!periodId || ex.academicPeriodId === periodId)
                && ex.status !== "CANCELLED")
            : [];
        marksExamSelect.innerHTML = `<option value="">None / General Assessment</option>` +
            matchingExams.map((ex) => `<option value="${escapeHtml(ex.id)}">${escapeHtml(ex.examinationName)} (${escapeHtml(ex.status)})</option>`).join("");
    }

    function renderMarksEntryTable() {
        const assign = getSelectedMarksAssignment();
        const componentId = marksComponentSelect.value;
        const component = (state.overview?.assessmentComponents || []).find((c) => c.id === componentId);

        if (!assign) {
            marksSaveBtn.disabled = true;
            marksMeta.textContent = "No active teaching assignment selected.";
            marksInfoNote.hidden = true;
            marksTableContainer.innerHTML = `<div class="empty-state">You have no active teaching assignment to enter marks for.</div>`;
            return;
        }

        if (!component) {
            marksSaveBtn.disabled = true;
            marksMeta.textContent = "Waiting for assessment component setup.";
            marksInfoNote.hidden = false;
            marksInfoNote.textContent = `No assessment components have been configured yet for ${assign.subjectCode} — ${assign.subjectName} in this academic period. Ask your School Administrator to configure assessment components under Marks & Grading.`;
            marksTableContainer.innerHTML = `<div class="empty-state">No assessment component available for marks entry.</div>`;
            return;
        }

        marksInfoNote.hidden = true;
        const students = (state.overview?.students || []).filter((s) => s.academicUnitId === assign.academicUnitId);
        const existingMap = new Map(
            (state.overview?.assessmentResults || [])
                .filter((ar) => ar.assessmentComponentId === component.id)
                .map((ar) => [ar.enrollmentId, ar])
        );

        const maxMarks = Number(component.maximumMarks || 100);
        const editableCount = students.filter((s) => {
            const ex = existingMap.get(s.enrollmentId);
            return !(ex && ex.status === "APPROVED");
        }).length;
        marksMeta.textContent = `${students.length} student(s) (${editableCount} editable) • Max Marks: ${maxMarks} • Weight: ${component.weightingPercentage}%`;
        marksSaveBtn.disabled = students.length === 0 || editableCount === 0 || state.isBusy;

        if (students.length === 0) {
            marksTableContainer.innerHTML = `<div class="empty-state">No actively enrolled students in ${escapeHtml(formatUnitLabel(assign))}.</div>`;
            return;
        }

        state.marksDraft.clear();
        marksTableContainer.innerHTML = `
            <div class="table-wrap">
                <table class="data-table">
                    <thead>
                        <tr>
                            <th>Admission No</th>
                            <th>Student Name</th>
                            <th>Marks (0 – ${escapeHtml(String(maxMarks))})</th>
                            <th>Remarks</th>
                            <th>Status</th>
                        </tr>
                    </thead>
                    <tbody>
                        ${students.map((s) => {
                            const existing = existingMap.get(s.enrollmentId);
                            const isApproved = existing && existing.status === "APPROVED";
                            const currentVal = existing ? String(existing.marksObtained) : "";
                            const currentRemark = existing?.remarks || "";
                            return `
                                <tr>
                                    <td><strong>${escapeHtml(s.admissionNumber)}</strong></td>
                                    <td>${escapeHtml(s.firstName)} ${escapeHtml(s.lastName)}</td>
                                    <td>
                                        <input type="number" class="form-control form-control-sm portal-mark-input"
                                            data-mark-enrollment="${escapeHtml(s.enrollmentId)}"
                                            min="0" max="${escapeHtml(String(maxMarks))}" step="0.5"
                                            value="${escapeHtml(currentVal)}"
                                            placeholder="0 - ${escapeHtml(String(maxMarks))}"
                                            ${isApproved ? "disabled" : ""}>
                                    </td>
                                    <td>
                                        <input type="text" class="form-control form-control-sm"
                                            data-mark-remark="${escapeHtml(s.enrollmentId)}"
                                            value="${escapeHtml(currentRemark)}"
                                            maxlength="255"
                                            placeholder="Optional remark"
                                            ${isApproved ? "disabled" : ""}>
                                    </td>
                                    <td>
                                        ${isApproved
                                            ? `<span class="badge badge-success">Approved (Locked)</span>`
                                            : existing
                                                ? `<span class="badge badge-warning">Draft (${escapeHtml(String(existing.marksObtained))})</span>`
                                                : `<span class="badge badge-info">Not Entered</span>`}
                                    </td>
                                </tr>
                            `;
                        }).join("")}
                    </tbody>
                </table>
            </div>
        `;

        marksTableContainer.querySelectorAll("[data-mark-enrollment]").forEach((input) => {
            input.addEventListener("input", () => {
                const eid = input.dataset.markEnrollment;
                const remarkInput = marksTableContainer.querySelector(`[data-mark-remark="${CSS.escape(eid)}"]`);
                state.marksDraft.set(eid, {
                    marks: input.value.trim(),
                    remarks: remarkInput ? remarkInput.value.trim() : ""
                });
            });
        });

        marksTableContainer.querySelectorAll("[data-mark-remark]").forEach((input) => {
            input.addEventListener("input", () => {
                const eid = input.dataset.markRemark;
                const markInput = marksTableContainer.querySelector(`[data-mark-enrollment="${CSS.escape(eid)}"]`);
                state.marksDraft.set(eid, {
                    marks: markInput ? markInput.value.trim() : "",
                    remarks: input.value.trim()
                });
            });
        });
    }

    async function handleSaveMarks() {
        const componentId = marksComponentSelect.value;
        const component = (state.overview?.assessmentComponents || []).find((c) => c.id === componentId);
        if (!component) {
            showBanner("error", "Please select an assessment component before saving marks.");
            return;
        }

        const maxMarks = Number(component.maximumMarks || 100);
        const examinationId = marksExamSelect.value || null;
        const entriesToSave = [];

        for (const [enrollmentId, draft] of state.marksDraft.entries()) {
            if (draft.marks === "") continue;
            const numeric = Number(draft.marks);
            if (Number.isNaN(numeric) || numeric < 0 || numeric > maxMarks) {
                showBanner("error", `Marks must be a valid number between 0 and ${maxMarks}.`);
                return;
            }
            entriesToSave.push({
                enrollmentId,
                assessmentComponentId: component.id,
                examinationId,
                marksObtained: numeric,
                remarks: draft.remarks || null
            });
        }

        if (entriesToSave.length === 0) {
            showBanner("warning", "Enter or update at least one student's mark before saving.");
            return;
        }

        state.isBusy = true;
        marksSaveBtn.disabled = true;
        marksSaveBtn.textContent = "⏳ Saving Marks...";
        marksStatusBadge.textContent = "Saving...";
        showBanner("info", `Saving marks for ${entriesToSave.length} student(s)...`);

        let savedCount = 0;
        const errors = [];
        try {
            for (const payload of entriesToSave) {
                try {
                    await apiRequest("/portal/teacher/me/marks", {
                        method: "POST",
                        body: JSON.stringify(payload)
                    });
                    savedCount += 1;
                } catch (err) {
                    errors.push(err.message);
                }
            }

            if (errors.length === 0) {
                showBanner("success", `Saved ${savedCount} mark record(s) as DRAFT for approval & grading.`);
                showToast(`Saved ${savedCount} mark record(s)!`, "success");
            } else {
                showBanner("warning", `Saved ${savedCount} mark(s), ${errors.length} failed: ${errors[0]}`);
                showToast(errors[0], "error");
            }
            await loadOverview();
        } finally {
            state.isBusy = false;
            marksSaveBtn.disabled = false;
            marksSaveBtn.textContent = "💾 Save Entered Marks";
            marksStatusBadge.textContent = "Ready";
        }
    }

    function renderPerformanceTable() {
        const all = state.overview?.classPerformance || [];
        const unitId = perfUnitSelect.value;
        const subId = perfSubjectSelect.value;
        const perId = perfPeriodSelect.value;

        const filtered = all.filter((r) =>
            (!unitId || r.academicUnitId === unitId)
            && (!subId || r.subjectId === subId)
            && (!perId || r.academicPeriodId === perId)
        );

        perfBadge.textContent = `${filtered.length} result${filtered.length === 1 ? "" : "s"}`;

        if (filtered.length === 0) {
            perfStats.innerHTML = "";
            perfContainer.innerHTML = `<div class="empty-state">No calculated class results match the selected filters yet.</div>`;
            return;
        }

        const scores = filtered.map((r) => Number(r.totalScore || 0));
        const avg = scores.reduce((a, b) => a + b, 0) / scores.length;
        const passed = filtered.filter((r) => r.passStatus === "PASSED").length;
        const passRate = (passed / filtered.length) * 100;
        const highest = Math.max(...scores);

        perfStats.innerHTML = `
            <div class="portal-stat-pill"><span>Class Average</span><strong>${avg.toFixed(1)}%</strong></div>
            <div class="portal-stat-pill"><span>Pass Rate</span><strong>${passRate.toFixed(1)}% (${passed}/${filtered.length})</strong></div>
            <div class="portal-stat-pill"><span>Highest Score</span><strong>${highest.toFixed(1)}%</strong></div>
        `;

        perfContainer.innerHTML = `
            <div class="table-wrap">
                <table class="data-table">
                    <thead>
                        <tr>
                            <th>Admission No</th>
                            <th>Student</th>
                            <th>Class</th>
                            <th>Subject</th>
                            <th>Period</th>
                            <th>Score</th>
                            <th>Grade</th>
                            <th>Outcome</th>
                            <th>Status</th>
                        </tr>
                    </thead>
                    <tbody>
                        ${filtered.map((r) => `
                            <tr>
                                <td><strong>${escapeHtml(r.admissionNumber)}</strong></td>
                                <td>${escapeHtml(r.studentName)}</td>
                                <td>${escapeHtml(r.unitLabel)}</td>
                                <td>${escapeHtml(r.subjectCode)} — ${escapeHtml(r.subjectName)}</td>
                                <td>${escapeHtml(r.periodName)}</td>
                                <td><strong>${Number(r.totalScore || 0).toFixed(1)}%</strong></td>
                                <td><span class="badge badge-info">${escapeHtml(r.gradeLabel || "-")}</span></td>
                                <td><span class="badge ${r.passStatus === "PASSED" ? "badge-success" : "badge-danger"}">${r.passStatus === "PASSED" ? "Passed" : "Needs Improvement"}</span></td>
                                <td>${resultStatusBadge(r.status)}</td>
                            </tr>
                        `).join("")}
                    </tbody>
                </table>
            </div>
        `;
    }

    function renderProfile() {
        const t = state.overview?.teacher;
        const user = authStore.getUser();
        const school = user?.institution || { name: "Your School" };
        if (!t) {
            profileContainer.innerHTML = `<div class="glass-card"><div class="card-body"><div class="empty-state">No linked teacher profile found.</div></div></div>`;
            return;
        }

        profileContainer.innerHTML = `
            <div id="tp-self-avatar-host" style="grid-column:1 / -1;"></div>
            <div class="glass-card">
                <div class="card-header"><h3>👤 Personal &amp; Professional Profile</h3></div>
                <div class="card-body portal-detail-grid">
                    <div><strong>Full Name:</strong> ${escapeHtml(t.firstName)} ${escapeHtml(t.lastName)}</div>
                    <div><strong>Staff Number:</strong> ${escapeHtml(t.staffNumber || "-")}</div>
                    <div><strong>Department:</strong> ${escapeHtml(t.department || "-")}</div>
                    <div><strong>Qualification:</strong> ${escapeHtml(t.qualification || "-")}</div>
                    <div><strong>Specialization:</strong> ${escapeHtml(t.specialization || "-")}</div>
                    <div><strong>Employment Type:</strong> ${escapeHtml(t.employmentType || "-")}</div>
                    <div><strong>Employment Status:</strong> <span class="badge badge-success">${escapeHtml(t.employmentStatus || "ACTIVE")}</span></div>
                    <div><strong>Joined Date:</strong> ${escapeHtml(t.joinedAt || "-")}</div>
                    <div><strong>Email:</strong> ${escapeHtml(t.email || user?.email || "-")}</div>
                    <div><strong>Phone:</strong> ${escapeHtml(t.phoneNumber || "-")}</div>
                </div>
            </div>
            <div class="glass-card">
                <div class="card-header"><h3>🔐 Tenant &amp; Access Scope</h3></div>
                <div class="card-body portal-detail-grid">
                    <div><strong>Institution:</strong> ${escapeHtml(school.name)}</div>
                    <div><strong>Access Scope:</strong> Assigned Classes &amp; Subjects Only</div>
                    <div><strong>Identity Source:</strong> Verified JWT Principal (Server-Derived)</div>
                    <div><strong>Row-Level Security:</strong> <span class="badge badge-success">PostgreSQL RLS Enforced</span></div>
                    ${t.bio ? `<div class="full-width"><strong>Bio:</strong> ${escapeHtml(t.bio)}</div>` : ""}
                </div>
            </div>
            ${renderChangePasswordCard()}
        `;
        mountSelfAvatarCard(profileContainer.querySelector("#tp-self-avatar-host"), {
            displayName: `${t.firstName} ${t.lastName}`.trim(),
            initials: getInitials(t.firstName, t.lastName, "TC")
        });
        bindChangePasswordForm(profileContainer);
    }

    async function loadOverview() {
        state.isBusy = true;
        refreshBtn.disabled = true;
        attSaveBtn.disabled = true;
        marksSaveBtn.disabled = true;
        attStatusBadge.textContent = "Loading...";
        marksStatusBadge.textContent = "Loading...";
        try {
            const res = await apiRequest("/portal/teacher/me");
            state.overview = res?.data || null;
            state.isBusy = false;
            renderKpisAndHeader();
            renderAssignmentsAndRoster();
            populateAttendanceSelectors();
            populateMarksAndPerformanceSelectors();
            renderProfile();
            attStatusBadge.textContent = "Ready";
            marksStatusBadge.textContent = "Ready";
        } catch (err) {
            state.isBusy = false;
            attStatusBadge.textContent = "Unavailable";
            marksStatusBadge.textContent = "Unavailable";
            assignBadge.textContent = "Unavailable";
            showBanner("error", err.message || "Unable to load Teacher Portal data.");
            assignmentsContainer.innerHTML = `<div class="empty-state">${escapeHtml(err.message || "Unable to load teacher assignments.")}</div>`;
            rosterContainer.innerHTML = `<div class="empty-state">Roster unavailable.</div>`;
            attRegisterContainer.innerHTML = `<div class="empty-state">Attendance register unavailable.</div>`;
            attHistoryContainer.innerHTML = `<div class="empty-state">Attendance history unavailable.</div>`;
            marksTableContainer.innerHTML = `<div class="empty-state">Marks entry unavailable.</div>`;
            perfContainer.innerHTML = `<div class="empty-state">Class performance unavailable.</div>`;
        } finally {
            state.isBusy = false;
            refreshBtn.disabled = false;
        }
    }

    // Bind events once
    tabs.forEach((btn) => btn.addEventListener("click", () => switchTab(btn.dataset.tpTab)));
    refreshBtn.addEventListener("click", () => { showBanner("", ""); loadOverview(); });
    rosterUnitFilter.addEventListener("change", () => renderRosterTable());

    attUnitSelect.addEventListener("change", () => {
        state.attendanceMarks.clear();
        syncAttendanceSubjectsForUnit();
        renderAttendanceRegister();
    });
    attAllPresentBtn.addEventListener("click", () => {
        const unitId = attUnitSelect.value;
        (state.overview?.students || [])
            .filter((s) => s.academicUnitId === unitId)
            .forEach((s) => {
                const cur = state.attendanceMarks.get(s.studentId) || { status: "PRESENT", remarks: "" };
                cur.status = "PRESENT";
                state.attendanceMarks.set(s.studentId, cur);
            });
        renderAttendanceRegister();
    });
    attSaveBtn.addEventListener("click", handleSaveAttendance);
    attDetailClose.addEventListener("click", () => { attDetailCard.hidden = true; });

    marksAssignmentSelect.addEventListener("change", () => {
        syncMarksComponentsAndExams();
        renderMarksEntryTable();
    });
    marksPeriodSelect.addEventListener("change", () => {
        syncMarksComponentsAndExams();
        renderMarksEntryTable();
    });
    marksComponentSelect.addEventListener("change", () => renderMarksEntryTable());
    marksSaveBtn.addEventListener("click", handleSaveMarks);

    perfUnitSelect.addEventListener("change", () => renderPerformanceTable());
    perfSubjectSelect.addEventListener("change", () => renderPerformanceTable());
    perfPeriodSelect.addEventListener("change", () => renderPerformanceTable());

    loadOverview();
}
