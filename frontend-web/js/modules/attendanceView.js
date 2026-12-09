import { apiRequest } from "../core/apiClient.js";
import { authStore } from "../core/authStore.js";
import { escapeHtml } from "../components/modal.js";
import { showToast } from "../components/toast.js";

const ATTENDANCE_STATUSES = [
    { value: "PRESENT", label: "Present", css: "present" },
    { value: "ABSENT", label: "Absent", css: "absent" },
    { value: "LATE", label: "Late", css: "late" },
    { value: "EXCUSED", label: "Excused", css: "excused" }
];

function todayIsoDate() {
    const now = new Date();
    const y = now.getFullYear();
    const m = String(now.getMonth() + 1).padStart(2, "0");
    const d = String(now.getDate()).padStart(2, "0");
    return `${y}-${m}-${d}`;
}

function formatUnitLabel(unit) {
    if (!unit) return "Unknown Class";
    const stream = unit.streamName ? ` (${unit.streamName})` : "";
    return `${unit.unitCode} — ${unit.unitName}${stream}`;
}

/**
 * Interactive School Admin Attendance Register.
 * Uses ONLY verified live Spring Boot REST endpoints under /api/v1:
 *  - GET  /api/v1/academic-years
 *  - GET  /api/v1/academic-periods?academicYearId={id}
 *  - GET  /api/v1/academic-units
 *  - GET  /api/v1/students?status=ACTIVE&size=100
 *  - GET  /api/v1/students/{id}/enrollments
 *  - GET  /api/v1/attendance/sessions
 *  - GET  /api/v1/attendance/sessions/{id}
 *  - POST /api/v1/attendance/sessions
 *  - POST /api/v1/attendance/sessions/{id}/records
 */
export async function renderAttendanceView() {
    const user = authStore.getUser();
    const schoolName = user?.institution?.name || "Your School";

    if (authStore.isDemoMode() || !authStore.getAccessToken()) {
        return {
            html: `
                <section class="hero-banner">
                    <div>
                        <h2>Attendance Register — ${escapeHtml(schoolName)}</h2>
                        <p>Capture daily class attendance with Present, Absent, Late, and Excused tracking.</p>
                    </div>
                </section>
                <div class="glass-card">
                    <div class="card-header"><h3>Live Backend Login Required</h3></div>
                    <div class="card-body">
                        <div class="attendance-alert warning" role="alert">
                            Sign in with a live School Admin account connected to the Spring Boot backend to load your school's academic years, classes, student roster, and attendance history.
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
                    <h2>Attendance Register</h2>
                    <p>Record and review daily class attendance for ${escapeHtml(schoolName)} (strictly isolated to your institution).</p>
                </div>
                <button type="button" class="btn btn-ghost" id="att-refresh-all-btn">🔄 Refresh All</button>
            </section>

            <section class="kpi-grid" id="att-kpi-grid" aria-live="polite">
                <div class="kpi-card blue"><div class="kpi-icon">👥</div><div><div class="kpi-value" id="att-kpi-total">0</div><div class="kpi-label">Roster Students</div></div></div>
                <div class="kpi-card green"><div class="kpi-icon">✅</div><div><div class="kpi-value" id="att-kpi-present">0</div><div class="kpi-label">Present</div></div></div>
                <div class="kpi-card red"><div class="kpi-icon">❌</div><div><div class="kpi-value" id="att-kpi-absent">0</div><div class="kpi-label">Absent</div></div></div>
                <div class="kpi-card orange"><div class="kpi-icon">⏰</div><div><div class="kpi-value" id="att-kpi-late-excused">0 / 0</div><div class="kpi-label">Late / Excused</div></div></div>
            </section>

            <div class="glass-card">
                <div class="card-header">
                    <h3>📅 Register Controls</h3>
                    <span class="badge badge-info" id="att-session-mode-badge">Loading...</span>
                </div>
                <div class="card-body">
                    <div id="att-banner-area"></div>

                    <form id="att-filter-form" class="attendance-filter-grid" novalidate>
                        <div class="form-group">
                            <label class="form-label" for="att-year">Academic Year <span class="req">*</span></label>
                            <select class="form-control" id="att-year" name="academicYearId" required>
                                <option value="">Loading academic years...</option>
                            </select>
                        </div>

                        <div class="form-group">
                            <label class="form-label" for="att-unit">Class / Academic Unit <span class="req">*</span></label>
                            <select class="form-control" id="att-unit" name="academicUnitId" required>
                                <option value="">Loading classes...</option>
                            </select>
                        </div>

                        <div class="form-group">
                            <label class="form-label" for="att-date">Attendance Date <span class="req">*</span></label>
                            <input class="form-control" type="date" id="att-date" name="sessionDate" value="${todayIsoDate()}" required>
                        </div>
                    </form>

                    <div class="attendance-roster-toolbar">
                        <div class="toolbar-filters">
                            <button type="button" class="btn btn-success btn-sm" id="att-mark-all-present">✅ Mark All Present</button>
                            <button type="button" class="btn btn-danger btn-sm" id="att-mark-all-absent">❌ Mark All Absent</button>
                            <label class="attendance-checkbox-label" id="att-fallback-wrap" style="display:none;">
                                <input type="checkbox" id="att-include-unenrolled">
                                <span>Include active school students without formal class enrollment</span>
                            </label>
                        </div>
                        <button type="button" class="btn btn-primary" id="att-save-btn" disabled>💾 Save Attendance</button>
                    </div>

                    <div id="att-roster-container">
                        <div class="empty-state">Loading academic years, classes, and student roster...</div>
                    </div>
                </div>
            </div>

            <div class="glass-card">
                <div class="card-header">
                    <h3>📊 Attendance History</h3>
                    <button type="button" class="btn btn-ghost btn-sm" id="att-refresh-history-btn">🔄 Refresh History</button>
                </div>
                <div class="card-body" id="att-history-container">
                    <div class="empty-state">Loading attendance history...</div>
                </div>
            </div>
        `,
        bind: (root) => {
            initAttendanceController(root);
        }
    };
}

function initAttendanceController(root) {
    const yearSelect = root.querySelector("#att-year");
    const unitSelect = root.querySelector("#att-unit");
    const dateInput = root.querySelector("#att-date");
    const bannerArea = root.querySelector("#att-banner-area");
    const modeBadge = root.querySelector("#att-session-mode-badge");
    const rosterContainer = root.querySelector("#att-roster-container");
    const historyContainer = root.querySelector("#att-history-container");
    const saveBtn = root.querySelector("#att-save-btn");
    const markAllPresentBtn = root.querySelector("#att-mark-all-present");
    const markAllAbsentBtn = root.querySelector("#att-mark-all-absent");
    const refreshAllBtn = root.querySelector("#att-refresh-all-btn");
    const refreshHistoryBtn = root.querySelector("#att-refresh-history-btn");
    const fallbackWrap = root.querySelector("#att-fallback-wrap");
    const includeUnenrolledCheckbox = root.querySelector("#att-include-unenrolled");

    const kpiTotal = root.querySelector("#att-kpi-total");
    const kpiPresent = root.querySelector("#att-kpi-present");
    const kpiAbsent = root.querySelector("#att-kpi-absent");
    const kpiLateExcused = root.querySelector("#att-kpi-late-excused");

    const state = {
        academicYears: [],
        periodsByYear: new Map(),
        academicUnits: [],
        unitMap: new Map(),
        allActiveStudents: [],
        enrollmentsByStudent: new Map(),
        historyRows: [],
        currentRoster: [],
        marks: new Map(), // studentId -> { status, remarks }
        existingSessionId: null,
        isLoading: false,
        isSaving: false
    };

    function showBanner(type, message) {
        if (!message) {
            bannerArea.innerHTML = "";
            return;
        }
        const role = type === "error" || type === "warning" ? "alert" : "status";
        bannerArea.innerHTML = `<div class="attendance-alert ${type}" role="${role}">${escapeHtml(message)}</div>`;
    }

    function updateKpis() {
        const total = state.currentRoster.length;
        let present = 0;
        let absent = 0;
        let late = 0;
        let excused = 0;

        for (const student of state.currentRoster) {
            const entry = state.marks.get(student.id);
            const status = entry?.status || "PRESENT";
            if (status === "PRESENT") present++;
            else if (status === "ABSENT") absent++;
            else if (status === "LATE") late++;
            else if (status === "EXCUSED") excused++;
        }

        kpiTotal.textContent = String(total);
        kpiPresent.textContent = String(present);
        kpiAbsent.textContent = String(absent);
        kpiLateExcused.textContent = `${late} / ${excused}`;
    }

    function updateSaveButtonState() {
        const hasUnit = Boolean(unitSelect.value);
        const hasDate = Boolean(dateInput.value);
        const hasRoster = state.currentRoster.length > 0;
        saveBtn.disabled = state.isLoading || state.isSaving || !hasUnit || !hasDate || !hasRoster;
        saveBtn.textContent = state.isSaving
            ? "⏳ Saving Attendance..."
            : (state.existingSessionId ? "💾 Update Attendance" : "💾 Save Attendance");
    }

    async function fetchAllActiveStudentsAndEnrollments() {
        const studentsRes = await apiRequest("/students?status=ACTIVE&size=100");
        const students = studentsRes.data?.items || [];
        state.allActiveStudents = students;
        state.enrollmentsByStudent.clear();

        if (students.length > 0) {
            await Promise.all(
                students.map(async (student) => {
                    try {
                        const enrollRes = await apiRequest(`/students/${student.id}/enrollments`);
                        state.enrollmentsByStudent.set(student.id, enrollRes.data || []);
                    } catch {
                        state.enrollmentsByStudent.set(student.id, []);
                    }
                })
            );
        }
    }

    async function fetchPeriodsForYear(yearId) {
        if (!yearId) return [];
        if (state.periodsByYear.has(yearId)) {
            return state.periodsByYear.get(yearId);
        }
        try {
            const res = await apiRequest(`/academic-periods?academicYearId=${encodeURIComponent(yearId)}`);
            const periods = res.data || [];
            state.periodsByYear.set(yearId, periods);
            return periods;
        } catch {
            return [];
        }
    }

    async function loadHistory() {
        historyContainer.innerHTML = `<div class="empty-state">Loading attendance history from server...</div>`;
        try {
            const sessionsRes = await apiRequest("/attendance/sessions");
            const sessions = (sessionsRes.data || []).slice(0, 25);

            if (sessions.length === 0) {
                state.historyRows = [];
                historyContainer.innerHTML = `<div class="empty-state">No attendance sessions have been saved yet. Select a class and date above, mark attendance, and click <strong>Save Attendance</strong>.</div>`;
                return;
            }

            const enriched = await Promise.all(
                sessions.map(async (session) => {
                    try {
                        const summaryRes = await apiRequest(`/attendance/sessions/${session.id}`);
                        return { session, summary: summaryRes.data };
                    } catch {
                        return {
                            session,
                            summary: {
                                sessionId: session.id,
                                totalStudents: 0,
                                presentCount: 0,
                                absentCount: 0,
                                lateCount: 0,
                                excusedCount: 0,
                                attendancePercentage: 0,
                                records: []
                            }
                        };
                    }
                })
            );

            state.historyRows = enriched;
            renderHistoryTable();
        } catch (err) {
            historyContainer.innerHTML = `<div class="attendance-alert error" role="alert">Failed to load attendance history: ${escapeHtml(err.message)}</div>`;
        }
    }

    function renderHistoryTable() {
        if (state.historyRows.length === 0) {
            historyContainer.innerHTML = `<div class="empty-state">No attendance sessions recorded yet.</div>`;
            return;
        }

        historyContainer.innerHTML = `
            <div class="table-responsive">
                <table class="data-table">
                    <thead>
                        <tr>
                            <th>Date</th>
                            <th>Class</th>
                            <th>Total Students</th>
                            <th>Present</th>
                            <th>Absent</th>
                            <th>Late</th>
                            <th>Excused</th>
                            <th>Action</th>
                        </tr>
                    </thead>
                    <tbody>
                        ${state.historyRows.map(({ session, summary }) => {
                            const unit = state.unitMap.get(session.academicUnitId);
                            const classLabel = unit ? formatUnitLabel(unit) : session.academicUnitId;
                            return `
                                <tr>
                                    <td><strong>${escapeHtml(session.sessionDate)}</strong></td>
                                    <td>${escapeHtml(classLabel)}</td>
                                    <td><strong>${summary.totalStudents}</strong></td>
                                    <td><span class="badge badge-success">${summary.presentCount}</span></td>
                                    <td><span class="badge badge-danger">${summary.absentCount}</span></td>
                                    <td><span class="badge badge-warning">${summary.lateCount}</span></td>
                                    <td><span class="badge badge-info">${summary.excusedCount}</span></td>
                                    <td>
                                        <button type="button" class="btn btn-ghost btn-sm" data-open-session="${escapeHtml(session.id)}">Open</button>
                                    </td>
                                </tr>
                            `;
                        }).join("")}
                    </tbody>
                </table>
            </div>
        `;

        historyContainer.querySelectorAll("[data-open-session]").forEach((btn) => {
            btn.addEventListener("click", async () => {
                const target = state.historyRows.find(r => r.session.id === btn.dataset.openSession);
                if (!target) return;
                unitSelect.value = target.session.academicUnitId || "";
                dateInput.value = target.session.sessionDate || todayIsoDate();
                await loadRosterAndExistingSession();
                root.querySelector("#att-filter-form")?.scrollIntoView({ behavior: "smooth", block: "start" });
            });
        });
    }

    async function loadRosterAndExistingSession() {
        const selectedYearId = yearSelect.value;
        const selectedUnitId = unitSelect.value;
        const selectedDate = dateInput.value;

        state.existingSessionId = null;
        state.marks.clear();

        if (!selectedUnitId || !selectedDate) {
            state.currentRoster = [];
            modeBadge.textContent = "Select Class & Date";
            rosterContainer.innerHTML = `<div class="empty-state">Select an Academic Year, Class / Academic Unit, and Date to load the student roster.</div>`;
            updateKpis();
            updateSaveButtonState();
            return;
        }

        state.isLoading = true;
        updateSaveButtonState();
        modeBadge.textContent = "Loading roster...";
        rosterContainer.innerHTML = `<div class="empty-state">Loading class roster and checking saved attendance...</div>`;

        try {
            // 1. Resolve enrolled students for selected (class, academic year)
            const enrolledStudents = state.allActiveStudents.filter((student) => {
                const enrollments = state.enrollmentsByStudent.get(student.id) || [];
                return enrollments.some((e) => {
                    const active = !e.enrollmentStatus || e.enrollmentStatus === "ACTIVE";
                    const unitMatch = e.academicUnitId === selectedUnitId;
                    const yearMatch = !selectedYearId || e.academicYearId === selectedYearId;
                    return active && unitMatch && yearMatch;
                });
            });

            // 2. Check if an attendance session already exists for (selectedUnitId, selectedDate)
            let savedRecordsByStudent = new Map();
            const matchingHistory = state.historyRows.find(
                (r) => r.session.academicUnitId === selectedUnitId && r.session.sessionDate === selectedDate
            );

            let matchedSessionId = matchingHistory?.session?.id || null;
            if (!matchedSessionId) {
                const byDateRes = await apiRequest(`/attendance/sessions?date=${encodeURIComponent(selectedDate)}`);
                const dateSessions = byDateRes.data || [];
                const found = dateSessions.find((s) => s.academicUnitId === selectedUnitId);
                matchedSessionId = found?.id || null;
            }

            if (matchedSessionId) {
                state.existingSessionId = matchedSessionId;
                const summaryRes = await apiRequest(`/attendance/sessions/${matchedSessionId}`);
                const records = summaryRes.data?.records || [];
                for (const rec of records) {
                    savedRecordsByStudent.set(rec.studentId, {
                        status: rec.status,
                        remarks: rec.remarks || ""
                    });
                }
            }

            // 3. Determine active roster cleanly without inventing endpoints
            let roster = enrolledStudents;
            if (enrolledStudents.length === 0 && state.allActiveStudents.length > 0) {
                fallbackWrap.style.display = "inline-flex";
                if (!includeUnenrolledCheckbox.dataset.userToggled) {
                    includeUnenrolledCheckbox.checked = true;
                }
                if (includeUnenrolledCheckbox.checked) {
                    roster = state.allActiveStudents;
                }
            } else {
                fallbackWrap.style.display = "none";
                includeUnenrolledCheckbox.checked = false;
                delete includeUnenrolledCheckbox.dataset.userToggled;
            }

            // Also ensure any student who already has a saved record in this session appears in the roster
            if (savedRecordsByStudent.size > 0) {
                const rosterIds = new Set(roster.map((s) => s.id));
                for (const student of state.allActiveStudents) {
                    if (savedRecordsByStudent.has(student.id) && !rosterIds.has(student.id)) {
                        roster = [...roster, student];
                    }
                }
            }

            state.currentRoster = roster;

            for (const student of roster) {
                if (savedRecordsByStudent.has(student.id)) {
                    state.marks.set(student.id, { ...savedRecordsByStudent.get(student.id) });
                } else {
                    state.marks.set(student.id, { status: "PRESENT", remarks: "" });
                }
            }

            if (state.existingSessionId) {
                modeBadge.textContent = "Saved Session Loaded";
                showBanner("info", `Loaded existing attendance session for ${selectedDate}. Update any student status and click Update Attendance to save changes.`);
            } else if (enrolledStudents.length === 0 && roster.length > 0) {
                modeBadge.textContent = "New Session (Active School Roster)";
                showBanner("info", `No formal class enrollments found for this class/year yet. Displaying ${roster.length} active school student(s) so you can record attendance.`);
            } else {
                modeBadge.textContent = "New Session";
                showBanner("", "");
            }

            renderRosterTable();
        } catch (err) {
            showBanner("error", `Failed to load attendance roster: ${err.message}`);
            rosterContainer.innerHTML = `<div class="empty-state">Unable to load student roster.</div>`;
        } finally {
            state.isLoading = false;
            updateKpis();
            updateSaveButtonState();
        }
    }

    function renderRosterTable() {
        if (state.currentRoster.length === 0) {
            rosterContainer.innerHTML = `
                <div class="empty-state">
                    No students available for this class yet. Register students in <strong>Students</strong> (and enroll them into this class) to record attendance.
                </div>
            `;
            return;
        }

        const selectedYearId = yearSelect.value;
        const selectedUnitId = unitSelect.value;

        rosterContainer.innerHTML = `
            <div class="table-responsive">
                <table class="data-table attendance-table">
                    <thead>
                        <tr>
                            <th>#</th>
                            <th>Admission No.</th>
                            <th>Student Name</th>
                            <th>Attendance Status</th>
                            <th>Remarks</th>
                        </tr>
                    </thead>
                    <tbody>
                        ${state.currentRoster.map((student, index) => {
                            const entry = state.marks.get(student.id) || { status: "PRESENT", remarks: "" };
                            const enrollments = state.enrollmentsByStudent.get(student.id) || [];
                            const matchingEnroll = enrollments.find(
                                (e) => e.academicUnitId === selectedUnitId && (!selectedYearId || e.academicYearId === selectedYearId)
                            );
                            const rollTag = matchingEnroll?.rollNumber ? ` <span class="badge badge-info">Roll ${escapeHtml(matchingEnroll.rollNumber)}</span>` : "";

                            return `
                                <tr data-student-row="${escapeHtml(student.id)}">
                                    <td>${index + 1}</td>
                                    <td><strong>${escapeHtml(student.admissionNumber)}</strong></td>
                                    <td>${escapeHtml(student.firstName)} ${escapeHtml(student.lastName)}${rollTag}</td>
                                    <td>
                                        <div class="attendance-status-group" role="radiogroup" aria-label="Status for ${escapeHtml(student.firstName)} ${escapeHtml(student.lastName)}">
                                            ${ATTENDANCE_STATUSES.map((st) => `
                                                <label class="attendance-pill ${st.css} ${entry.status === st.value ? "selected" : ""}">
                                                    <input
                                                        type="radio"
                                                        name="att-status-${escapeHtml(student.id)}"
                                                        value="${st.value}"
                                                        data-student-id="${escapeHtml(student.id)}"
                                                        ${entry.status === st.value ? "checked" : ""}
                                                    >
                                                    <span>${st.label}</span>
                                                </label>
                                            `).join("")}
                                        </div>
                                    </td>
                                    <td>
                                        <input
                                            type="text"
                                            class="form-control attendance-remarks-input"
                                            placeholder="Optional remark..."
                                            value="${escapeHtml(entry.remarks || "")}"
                                            data-remarks-student="${escapeHtml(student.id)}"
                                        >
                                    </td>
                                </tr>
                            `;
                        }).join("")}
                    </tbody>
                </table>
            </div>
        `;

        rosterContainer.querySelectorAll('input[type="radio"][data-student-id]').forEach((radio) => {
            radio.addEventListener("change", () => {
                const studentId = radio.dataset.studentId;
                const current = state.marks.get(studentId) || { status: "PRESENT", remarks: "" };
                current.status = radio.value;
                state.marks.set(studentId, current);

                const group = radio.closest(".attendance-status-group");
                if (group) {
                    group.querySelectorAll(".attendance-pill").forEach((pill) => pill.classList.remove("selected"));
                    radio.closest(".attendance-pill")?.classList.add("selected");
                }
                updateKpis();
            });
        });

        rosterContainer.querySelectorAll("input[data-remarks-student]").forEach((input) => {
            input.addEventListener("input", () => {
                const studentId = input.dataset.remarksStudent;
                const current = state.marks.get(studentId) || { status: "PRESENT", remarks: "" };
                current.remarks = input.value;
                state.marks.set(studentId, current);
            });
        });
    }

    function markAll(status) {
        if (state.currentRoster.length === 0) return;
        for (const student of state.currentRoster) {
            const current = state.marks.get(student.id) || { status, remarks: "" };
            current.status = status;
            state.marks.set(student.id, current);
        }
        renderRosterTable();
        updateKpis();
    }

    async function handleSaveAttendance() {
        const selectedYearId = yearSelect.value;
        const selectedUnitId = unitSelect.value;
        const selectedDate = dateInput.value;

        if (state.academicYears.length > 0 && !selectedYearId) {
            showBanner("error", "Please select an Academic Year before saving attendance.");
            yearSelect.focus();
            return;
        }
        if (!selectedUnitId) {
            showBanner("error", "Please select a Class / Academic Unit before saving attendance.");
            unitSelect.focus();
            return;
        }
        if (!selectedDate) {
            showBanner("error", "Please choose an Attendance Date before saving.");
            dateInput.focus();
            return;
        }
        if (state.currentRoster.length === 0) {
            showBanner("error", "There are no students in the roster to mark attendance for.");
            return;
        }

        const validStatuses = new Set(["PRESENT", "ABSENT", "LATE", "EXCUSED"]);
        const entries = [];
        for (const student of state.currentRoster) {
            const entry = state.marks.get(student.id);
            if (!entry || !validStatuses.has(entry.status)) {
                showBanner("error", `Please select a valid status for ${student.firstName} ${student.lastName}.`);
                return;
            }
            const trimmedRemark = (entry.remarks || "").trim();
            entries.push({
                studentId: student.id,
                status: entry.status,
                remarks: trimmedRemark.length > 0 ? trimmedRemark : null
            });
        }

        state.isSaving = true;
        updateSaveButtonState();
        showBanner("info", "Saving attendance to PostgreSQL...");

        try {
            let sessionId = state.existingSessionId;

            if (!sessionId) {
                const periods = await fetchPeriodsForYear(selectedYearId);
                const activePeriod = periods.find((p) => p.status === "ACTIVE") || periods[0] || null;

                const createPayload = {
                    academicUnitId: selectedUnitId,
                    academicPeriodId: activePeriod ? activePeriod.id : null,
                    subjectId: null,
                    teacherId: null,
                    sessionDate: selectedDate,
                    sessionType: "CLASS"
                };

                const sessionRes = await apiRequest("/attendance/sessions", {
                    method: "POST",
                    body: JSON.stringify(createPayload)
                });
                sessionId = sessionRes.data.id;
                state.existingSessionId = sessionId;
            }

            const batchPayload = {
                entries,
                markSessionCompleted: true
            };

            const summaryRes = await apiRequest(`/attendance/sessions/${sessionId}/records`, {
                method: "POST",
                body: JSON.stringify(batchPayload)
            });

            const summary = summaryRes.data;
            const successMsg = `Attendance saved for ${selectedDate}: ${summary.presentCount} Present, ${summary.absentCount} Absent, ${summary.lateCount} Late, ${summary.excusedCount} Excused (${summary.attendancePercentage}% present).`;
            modeBadge.textContent = "Saved Session Loaded";
            showBanner("success", successMsg);
            showToast("Attendance saved successfully!", "success");

            await loadHistory();
        } catch (err) {
            const detail = err.fieldErrors?.length
                ? ` (${err.fieldErrors.map(f => `${f.field}: ${f.message}`).join(", ")})`
                : "";
            showBanner("error", `Failed to save attendance: ${err.message}${detail}`);
            showToast(err.message, "error");
        } finally {
            state.isSaving = false;
            updateSaveButtonState();
        }
    }

    async function bootstrapData() {
        state.isLoading = true;
        updateSaveButtonState();
        showBanner("", "");

        try {
            const [yearsRes, unitsRes] = await Promise.all([
                apiRequest("/academic-years"),
                apiRequest("/academic-units"),
                fetchAllActiveStudentsAndEnrollments()
            ]);

            state.academicYears = yearsRes.data || [];
            state.academicUnits = unitsRes.data || [];
            state.unitMap.clear();
            state.academicUnits.forEach((u) => state.unitMap.set(u.id, u));

            // Populate Academic Year selector
            if (state.academicYears.length === 0) {
                yearSelect.innerHTML = `<option value="">No academic years configured yet</option>`;
            } else {
                const activeYear = state.academicYears.find((y) => y.status === "ACTIVE") || state.academicYears[0];
                yearSelect.innerHTML = state.academicYears.map((y) => `
                    <option value="${escapeHtml(y.id)}" ${y.id === activeYear.id ? "selected" : ""}>
                        ${escapeHtml(y.yearName)} (${escapeHtml(y.status)})
                    </option>
                `).join("");
            }

            // Populate Class / Academic Unit selector
            if (state.academicUnits.length === 0) {
                unitSelect.innerHTML = `<option value="">No classes configured yet</option>`;
            } else {
                unitSelect.innerHTML = state.academicUnits.map((u, idx) => `
                    <option value="${escapeHtml(u.id)}" ${idx === 0 ? "selected" : ""}>
                        ${escapeHtml(formatUnitLabel(u))}
                    </option>
                `).join("");
            }

            await loadHistory();
            await loadRosterAndExistingSession();
        } catch (err) {
            showBanner("error", `Failed to initialize Attendance Register: ${err.message}`);
            rosterContainer.innerHTML = `<div class="empty-state">Unable to load attendance data from server.</div>`;
        } finally {
            state.isLoading = false;
            updateSaveButtonState();
        }
    }

    yearSelect.addEventListener("change", () => loadRosterAndExistingSession());
    unitSelect.addEventListener("change", () => loadRosterAndExistingSession());
    dateInput.addEventListener("change", () => loadRosterAndExistingSession());
    includeUnenrolledCheckbox.addEventListener("change", () => {
        includeUnenrolledCheckbox.dataset.userToggled = "true";
        loadRosterAndExistingSession();
    });
    markAllPresentBtn.addEventListener("click", () => markAll("PRESENT"));
    markAllAbsentBtn.addEventListener("click", () => markAll("ABSENT"));
    saveBtn.addEventListener("click", () => handleSaveAttendance());
    refreshHistoryBtn.addEventListener("click", () => loadHistory());
    refreshAllBtn.addEventListener("click", () => bootstrapData());

    bootstrapData();
}
