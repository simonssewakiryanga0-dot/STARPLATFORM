import { apiRequest } from "../core/apiClient.js";
import { authStore } from "../core/authStore.js";
import { escapeHtml, showModal } from "../components/modal.js";
import { showToast } from "../components/toast.js";

const COMPONENT_CACHE_PREFIX = "star_assessment_components_v1";

function componentCacheKey(institutionId, subjectId, academicPeriodId) {
    return `${COMPONENT_CACHE_PREFIX}:${institutionId || "inst"}:${subjectId}:${academicPeriodId}`;
}

function readCachedComponents(institutionId, subjectId, academicPeriodId) {
    try {
        const raw = sessionStorage.getItem(componentCacheKey(institutionId, subjectId, academicPeriodId));
        return raw ? JSON.parse(raw) : [];
    } catch {
        return [];
    }
}

function writeCachedComponents(institutionId, subjectId, academicPeriodId, components) {
    try {
        sessionStorage.setItem(
            componentCacheKey(institutionId, subjectId, academicPeriodId),
            JSON.stringify(components)
        );
    } catch {
        // Ignore storage quota errors
    }
}

function formatUnitLabel(unit) {
    if (!unit) return "All Classes / Unassigned";
    const stream = unit.streamName ? ` (${unit.streamName})` : "";
    return `${unit.unitCode} — ${unit.unitName}${stream}`;
}

function formatSubjectLabel(subject) {
    if (!subject) return "Unknown Subject";
    return `${subject.subjectCode} — ${subject.subjectName}`;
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

/**
 * Interactive School Admin Marks Entry & Automated Grading Module.
 * Uses ONLY verified existing Spring Boot REST endpoints under /api/v1:
 *  - GET  /api/v1/examinations
 *  - GET  /api/v1/academic-years
 *  - GET  /api/v1/academic-periods
 *  - GET  /api/v1/academic-units
 *  - GET  /api/v1/academic-units/{id}/subjects
 *  - GET  /api/v1/subjects
 *  - GET  /api/v1/students?status=ACTIVE&size=100
 *  - GET  /api/v1/students/{id}/enrollments
 *  - GET/POST /api/v1/grading-schemes
 *  - GET/POST /api/v1/grading-schemes/{id}/bands
 *  - POST /api/v1/assessment-components
 *  - POST /api/v1/assessment-results
 *  - POST /api/v1/assessment-results/{id}/approve
 *  - POST /api/v1/results/calculate
 *  - POST /api/v1/results/{id}/publish
 *  - GET  /api/v1/results?academicPeriodId={id}
 */
export async function renderResultsReportCardsView() {
    const user = authStore.getUser();
    const schoolName = user?.institution?.name || "Your School";

    if (authStore.isDemoMode() || !authStore.getAccessToken()) {
        return {
            html: `
                <section class="hero-banner">
                    <div>
                        <h2>Marks Entry &amp; Grading — ${escapeHtml(schoolName)}</h2>
                        <p>Enter student marks, approve assessments, run the automated grading engine, and review calculated results.</p>
                    </div>
                </section>
                <div class="glass-card">
                    <div class="card-header"><h3>Live Backend Login Required</h3></div>
                    <div class="card-body">
                        <div class="marks-alert warning" role="alert">
                            Sign in with a live School Admin account connected to the Spring Boot backend to enter student marks, calculate grades, and view results for your school.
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
                    <h2>Marks Entry &amp; Grading</h2>
                    <p>Capture examination marks, approve assessments, run automated grading, and view results for ${escapeHtml(schoolName)}.</p>
                </div>
                <button type="button" class="btn btn-ghost" id="mg-refresh-btn">🔄 Refresh All</button>
            </section>

            <section class="kpi-grid" aria-live="polite">
                <div class="kpi-card blue"><div class="kpi-icon">🎓</div><div><div class="kpi-value" id="mg-kpi-enrolled">0</div><div class="kpi-label">Enrolled Students</div></div></div>
                <div class="kpi-card purple"><div class="kpi-icon">✍️</div><div><div class="kpi-value" id="mg-kpi-entered">0</div><div class="kpi-label">Marks Saved (Session)</div></div></div>
                <div class="kpi-card orange"><div class="kpi-icon">🧮</div><div><div class="kpi-value" id="mg-kpi-calculated">0</div><div class="kpi-label">Calculated Results</div></div></div>
                <div class="kpi-card green"><div class="kpi-icon">✅</div><div><div class="kpi-value" id="mg-kpi-published">0</div><div class="kpi-label">Published Results</div></div></div>
            </section>

            <div class="glass-card">
                <div class="card-header">
                    <h3>📝 Step 1: Select Examination, Component &amp; Grading Scheme</h3>
                    <button type="button" class="btn btn-ghost btn-sm" id="mg-toggle-setup-btn">⚙️ Setup Scheme / Component</button>
                </div>
                <div class="card-body">
                    <div id="mg-banner-area"></div>

                    <div class="marks-selector-grid">
                        <div class="form-group">
                            <label class="form-label" for="mg-exam">Examination <span class="req">*</span></label>
                            <select class="form-control" id="mg-exam" required>
                                <option value="">Loading examinations...</option>
                            </select>
                        </div>

                        <div class="form-group">
                            <label class="form-label" for="mg-component">Assessment Component <span class="req">*</span></label>
                            <select class="form-control" id="mg-component" required>
                                <option value="">Select examination first...</option>
                            </select>
                        </div>

                        <div class="form-group">
                            <label class="form-label" for="mg-scheme">Grading Scheme <span class="req">*</span></label>
                            <select class="form-control" id="mg-scheme" required>
                                <option value="">Loading grading schemes...</option>
                            </select>
                        </div>
                    </div>

                    <div id="mg-exam-meta" class="marks-meta-strip"></div>
                    <div id="mg-bands-strip" class="marks-bands-strip"></div>

                    <div id="mg-setup-drawer" class="marks-setup-drawer" style="display:none;">
                        <div class="grid-2">
                            <div class="marks-setup-box">
                                <h4>➕ Create Assessment Component (for Selected Exam)</h4>
                                <form id="mg-component-form">
                                    <div class="form-group">
                                        <label class="form-label" for="mg-comp-name">Component Name <span class="req">*</span></label>
                                        <input class="form-control" id="mg-comp-name" required maxlength="150" placeholder="e.g. End of Term Exam">
                                    </div>
                                    <div class="form-grid">
                                        <div class="form-group">
                                            <label class="form-label" for="mg-comp-weight">Weighting (%) <span class="req">*</span></label>
                                            <input class="form-control" type="number" id="mg-comp-weight" min="0.01" max="100" step="0.01" value="100" required>
                                        </div>
                                        <div class="form-group">
                                            <label class="form-label" for="mg-comp-max">Maximum Marks <span class="req">*</span></label>
                                            <input class="form-control" type="number" id="mg-comp-max" min="1" step="0.5" value="100" required>
                                        </div>
                                    </div>
                                    <button type="submit" class="btn btn-primary btn-sm" id="mg-create-comp-btn">➕ Add Component</button>
                                </form>
                            </div>

                            <div class="marks-setup-box">
                                <h4>📏 Create Grading Scheme &amp; Grade Bands</h4>
                                <form id="mg-scheme-form" style="margin-bottom:14px;">
                                    <div class="form-grid">
                                        <div class="form-group">
                                            <label class="form-label" for="mg-scheme-name">Scheme Name <span class="req">*</span></label>
                                            <input class="form-control" id="mg-scheme-name" required maxlength="150" placeholder="e.g. Secondary Standard Scale">
                                        </div>
                                        <div class="form-group">
                                            <label class="form-label" for="mg-scheme-level">Academic Level</label>
                                            <input class="form-control" id="mg-scheme-level" maxlength="100" placeholder="e.g. SECONDARY">
                                        </div>
                                    </div>
                                    <button type="submit" class="btn btn-primary btn-sm" id="mg-create-scheme-btn">➕ Create Scheme</button>
                                </form>

                                <form id="mg-band-form">
                                    <div class="form-grid">
                                        <div class="form-group">
                                            <label class="form-label" for="mg-band-label">Grade Label <span class="req">*</span></label>
                                            <input class="form-control" id="mg-band-label" required maxlength="20" placeholder="e.g. A">
                                        </div>
                                        <div class="form-group">
                                            <label class="form-label" for="mg-band-points">Grade Points</label>
                                            <input class="form-control" type="number" id="mg-band-points" min="0" step="0.1" placeholder="e.g. 5.0">
                                        </div>
                                        <div class="form-group">
                                            <label class="form-label" for="mg-band-min">Min % <span class="req">*</span></label>
                                            <input class="form-control" type="number" id="mg-band-min" min="0" max="100" step="0.01" required placeholder="80">
                                        </div>
                                        <div class="form-group">
                                            <label class="form-label" for="mg-band-max">Max % <span class="req">*</span></label>
                                            <input class="form-control" type="number" id="mg-band-max" min="0" max="100" step="0.01" required placeholder="100">
                                        </div>
                                    </div>
                                    <div class="form-group">
                                        <label class="form-label" for="mg-band-desc">Description</label>
                                        <input class="form-control" id="mg-band-desc" maxlength="150" placeholder="e.g. Distinction">
                                    </div>
                                    <button type="submit" class="btn btn-success btn-sm" id="mg-add-band-btn">➕ Add Band to Selected Scheme</button>
                                </form>
                            </div>
                        </div>
                    </div>
                </div>
            </div>

            <div class="glass-card">
                <div class="card-header">
                    <h3>✍️ Step 2: Enter &amp; Approve Student Marks</h3>
                    <span class="badge badge-info" id="mg-roster-badge">0 students</span>
                </div>
                <div class="card-body">
                    <div class="marks-toolbar">
                        <div class="toolbar-filters">
                            <button type="button" class="btn btn-primary btn-sm" id="mg-save-draft-btn" disabled>💾 Save Draft Marks</button>
                            <button type="button" class="btn btn-success btn-sm" id="mg-save-approve-btn" disabled>✅ Save &amp; Approve Marks</button>
                        </div>
                        <button type="button" class="btn btn-warning" id="mg-calculate-all-btn" disabled>🧮 Calculate Results for Enrolled Students</button>
                    </div>

                    <div id="mg-roster-container">
                        <div class="empty-state">Select an examination to load enrolled students.</div>
                    </div>
                </div>
            </div>

            <div class="glass-card">
                <div class="card-header">
                    <h3>📊 Step 3: Calculated Results &amp; History</h3>
                    <div class="marks-header-controls">
                        <label class="marks-checkbox-label">
                            <input type="checkbox" id="mg-show-all-period">
                            <span>Show all subjects in period</span>
                        </label>
                        <button type="button" class="btn btn-ghost btn-sm" id="mg-refresh-results-btn">🔄 Refresh</button>
                    </div>
                </div>
                <div class="card-body" id="mg-results-container">
                    <div class="empty-state">Select an examination to view calculated results.</div>
                </div>
            </div>
        `,
        bind: (root) => {
            initMarksGradingController(root);
        }
    };
}

function initMarksGradingController(root) {
    const institutionId = authStore.getUser()?.institutionId || authStore.getUser()?.institution?.id || "inst";

    const examSelect = root.querySelector("#mg-exam");
    const componentSelect = root.querySelector("#mg-component");
    const schemeSelect = root.querySelector("#mg-scheme");
    const bannerArea = root.querySelector("#mg-banner-area");
    const examMeta = root.querySelector("#mg-exam-meta");
    const bandsStrip = root.querySelector("#mg-bands-strip");
    const setupDrawer = root.querySelector("#mg-setup-drawer");
    const toggleSetupBtn = root.querySelector("#mg-toggle-setup-btn");

    const compForm = root.querySelector("#mg-component-form");
    const compNameInput = root.querySelector("#mg-comp-name");
    const compWeightInput = root.querySelector("#mg-comp-weight");
    const compMaxInput = root.querySelector("#mg-comp-max");
    const createCompBtn = root.querySelector("#mg-create-comp-btn");

    const schemeForm = root.querySelector("#mg-scheme-form");
    const schemeNameInput = root.querySelector("#mg-scheme-name");
    const schemeLevelInput = root.querySelector("#mg-scheme-level");
    const createSchemeBtn = root.querySelector("#mg-create-scheme-btn");

    const bandForm = root.querySelector("#mg-band-form");
    const bandLabelInput = root.querySelector("#mg-band-label");
    const bandPointsInput = root.querySelector("#mg-band-points");
    const bandMinInput = root.querySelector("#mg-band-min");
    const bandMaxInput = root.querySelector("#mg-band-max");
    const bandDescInput = root.querySelector("#mg-band-desc");
    const addBandBtn = root.querySelector("#mg-add-band-btn");

    const rosterBadge = root.querySelector("#mg-roster-badge");
    const rosterContainer = root.querySelector("#mg-roster-container");
    const resultsContainer = root.querySelector("#mg-results-container");
    const saveDraftBtn = root.querySelector("#mg-save-draft-btn");
    const saveApproveBtn = root.querySelector("#mg-save-approve-btn");
    const calculateAllBtn = root.querySelector("#mg-calculate-all-btn");
    const showAllPeriodCheckbox = root.querySelector("#mg-show-all-period");
    const refreshBtn = root.querySelector("#mg-refresh-btn");
    const refreshResultsBtn = root.querySelector("#mg-refresh-results-btn");

    const kpiEnrolled = root.querySelector("#mg-kpi-enrolled");
    const kpiEntered = root.querySelector("#mg-kpi-entered");
    const kpiCalculated = root.querySelector("#mg-kpi-calculated");
    const kpiPublished = root.querySelector("#mg-kpi-published");

    const state = {
        examinations: [],
        examMap: new Map(),
        yearMap: new Map(),
        periodMap: new Map(),
        unitMap: new Map(),
        subjectMap: new Map(),
        schemes: [],
        bandsByScheme: new Map(),
        allActiveStudents: [],
        studentById: new Map(),
        enrollmentsByStudent: new Map(),
        enrollmentById: new Map(),
        studentByEnrollmentId: new Map(),
        currentRoster: [], // [{ student, enrollment }]
        components: [], // cached components for current exam's (subjectId, academicPeriodId)
        enteredMarks: new Map(), // enrollmentId -> { marksObtained, remarks, resultId, status }
        periodResults: [],
        subjectAssignedToUnit: null,
        isBusy: false
    };

    function showBanner(type, message) {
        if (!message) {
            bannerArea.innerHTML = "";
            return;
        }
        const role = type === "error" || type === "warning" ? "alert" : "status";
        bannerArea.innerHTML = `<div class="marks-alert ${type}" role="${role}">${escapeHtml(message)}</div>`;
    }

    function getSelectedExam() {
        return state.examMap.get(examSelect.value) || null;
    }

    function getSelectedComponent() {
        return state.components.find((c) => c.id === componentSelect.value) || null;
    }

    function getSelectedScheme() {
        return state.schemes.find((s) => s.id === schemeSelect.value) || null;
    }

    function getFilteredExamResults() {
        const exam = getSelectedExam();
        if (!exam) return [];
        const enrollmentIds = new Set(state.currentRoster.map((r) => r.enrollment.id));
        if (showAllPeriodCheckbox.checked) {
            return state.periodResults;
        }
        return state.periodResults.filter((r) => {
            const subjectMatch = r.subjectId === exam.subjectId;
            const unitMatch = !exam.academicUnitId || enrollmentIds.size === 0 || enrollmentIds.has(r.enrollmentId);
            return subjectMatch && unitMatch;
        });
    }

    function updateKpisAndButtons() {
        const exam = getSelectedExam();
        const comp = getSelectedComponent();
        const scheme = getSelectedScheme();
        const bands = scheme ? (state.bandsByScheme.get(scheme.id) || []) : [];

        let savedCount = 0;
        for (const row of state.currentRoster) {
            const rec = state.enteredMarks.get(row.enrollment.id);
            if (rec?.resultId) savedCount++;
        }

        const examResults = getFilteredExamResults();
        kpiEnrolled.textContent = String(state.currentRoster.length);
        kpiEntered.textContent = String(savedCount);
        kpiCalculated.textContent = String(examResults.length);
        kpiPublished.textContent = String(examResults.filter((r) => r.status === "PUBLISHED").length);

        const canEnter = !state.isBusy && Boolean(exam) && Boolean(comp) && state.currentRoster.length > 0;
        saveDraftBtn.disabled = !canEnter;
        saveApproveBtn.disabled = !canEnter;

        const canCalculate = !state.isBusy && Boolean(exam) && Boolean(scheme) && bands.length > 0 && state.currentRoster.length > 0;
        calculateAllBtn.disabled = !canCalculate;
    }

    async function loadStudentsAndEnrollments() {
        const res = await apiRequest("/students?status=ACTIVE&size=100");
        const students = res.data?.items || [];
        state.allActiveStudents = students;
        state.studentById.clear();
        state.enrollmentsByStudent.clear();
        state.enrollmentById.clear();
        state.studentByEnrollmentId.clear();

        students.forEach((s) => state.studentById.set(s.id, s));

        if (students.length > 0) {
            await Promise.all(
                students.map(async (student) => {
                    try {
                        const enRes = await apiRequest(`/students/${student.id}/enrollments`);
                        const list = enRes.data || [];
                        state.enrollmentsByStudent.set(student.id, list);
                        list.forEach((en) => {
                            state.enrollmentById.set(en.id, en);
                            state.studentByEnrollmentId.set(en.id, student);
                        });
                    } catch {
                        state.enrollmentsByStudent.set(student.id, []);
                    }
                })
            );
        }
    }

    async function loadSchemeBands(schemeId) {
        if (!schemeId) {
            bandsStrip.innerHTML = "";
            return [];
        }
        try {
            const res = await apiRequest(`/grading-schemes/${schemeId}/bands`);
            const bands = res.data || [];
            state.bandsByScheme.set(schemeId, bands);
            renderBandsStrip(bands);
            return bands;
        } catch (err) {
            bandsStrip.innerHTML = `<div class="marks-alert error" role="alert">Failed to load grade bands: ${escapeHtml(err.message)}</div>`;
            return [];
        }
    }

    function renderBandsStrip(bands) {
        const scheme = getSelectedScheme();
        if (!scheme) {
            bandsStrip.innerHTML = "";
            return;
        }
        if (!bands || bands.length === 0) {
            bandsStrip.innerHTML = `
                <div class="marks-alert warning" role="status">
                    Grading scheme <strong>${escapeHtml(scheme.schemeName)}</strong> has no grade boundaries yet. Click <strong>Setup Scheme / Component</strong> above to add non-overlapping grade bands before calculating results.
                </div>
            `;
            return;
        }
        bandsStrip.innerHTML = `
            <div class="marks-bands-list">
                <span class="marks-bands-title">Active Grade Bands (${escapeHtml(scheme.schemeName)}):</span>
                ${bands.map((b) => `
                    <span class="badge badge-info">
                        ${escapeHtml(b.gradeLabel)}: ${escapeHtml(String(b.minimumPercentage))}%–${escapeHtml(String(b.maximumPercentage))}%${b.gradePoints != null ? ` (${escapeHtml(String(b.gradePoints))} pts)` : ""}
                    </span>
                `).join("")}
            </div>
        `;
    }

    function renderComponentDropdown() {
        const exam = getSelectedExam();
        if (!exam) {
            componentSelect.innerHTML = `<option value="">Select examination first...</option>`;
            return;
        }
        state.components = readCachedComponents(institutionId, exam.subjectId, exam.academicPeriodId);
        if (state.components.length === 0) {
            componentSelect.innerHTML = `<option value="">No component created in this session — open Setup above</option>`;
        } else {
            componentSelect.innerHTML = state.components.map((c, idx) => `
                <option value="${escapeHtml(c.id)}" ${idx === 0 ? "selected" : ""}>
                    ${escapeHtml(c.componentName)} (${escapeHtml(String(c.weightingPercentage))}% • Max ${escapeHtml(String(c.maximumMarks))})
                </option>
            `).join("");
        }

        // Pre-fill component creation form with exam defaults
        compNameInput.value = exam.examinationName || "End of Term Exam";
        compMaxInput.value = exam.totalMarks != null ? String(exam.totalMarks) : "100";
    }

    async function loadExamContextAndRoster() {
        const exam = getSelectedExam();
        state.currentRoster = [];
        state.enteredMarks.clear();
        state.periodResults = [];
        state.subjectAssignedToUnit = null;

        if (!exam) {
            examMeta.innerHTML = "";
            rosterBadge.textContent = "0 students";
            rosterContainer.innerHTML = `<div class="empty-state">Select an examination above to load enrolled students.</div>`;
            resultsContainer.innerHTML = `<div class="empty-state">Select an examination above to view calculated results.</div>`;
            updateKpisAndButtons();
            return;
        }

        renderComponentDropdown();

        // Check whether subject is assigned to the exam's academic unit (existing GET /academic-units/{id}/subjects)
        if (exam.academicUnitId) {
            try {
                const usRes = await apiRequest(`/academic-units/${exam.academicUnitId}/subjects`);
                const assigned = usRes.data || [];
                state.subjectAssignedToUnit = assigned.some(
                    (u) => u.subjectId === exam.subjectId && u.academicYearId === exam.academicYearId
                );
            } catch {
                state.subjectAssignedToUnit = null;
            }
        }

        // Build enrolled class roster strictly for this exam's class and academic year
        const matchedRoster = [];
        for (const student of state.allActiveStudents) {
            const enrolls = state.enrollmentsByStudent.get(student.id) || [];
            const match = enrolls.find((en) => {
                const active = !en.enrollmentStatus || en.enrollmentStatus === "ACTIVE";
                const yearMatch = en.academicYearId === exam.academicYearId;
                const unitMatch = !exam.academicUnitId || en.academicUnitId === exam.academicUnitId;
                return active && yearMatch && unitMatch;
            });
            if (match) {
                matchedRoster.push({ student, enrollment: match });
            }
        }

        state.currentRoster = matchedRoster;
        renderExamMetaStrip(exam);
        renderRosterTable();
        await loadPeriodResults(exam.academicPeriodId);

        // Open setup drawer automatically if component or scheme is missing so admin knows what to configure
        const scheme = getSelectedScheme();
        const bands = scheme ? (state.bandsByScheme.get(scheme.id) || []) : [];
        if (state.components.length === 0 || !scheme || bands.length === 0) {
            setupDrawer.style.display = "block";
        }

        updateKpisAndButtons();
    }

    function renderExamMetaStrip(exam) {
        const year = state.yearMap.get(exam.academicYearId);
        const period = state.periodMap.get(exam.academicPeriodId);
        const unit = state.unitMap.get(exam.academicUnitId);
        const subject = state.subjectMap.get(exam.subjectId);

        const subjectNote = state.subjectAssignedToUnit === false
            ? `<span class="badge badge-warning">Subject not yet linked to class unit</span>`
            : state.subjectAssignedToUnit === true
                ? `<span class="badge badge-success">Subject assigned to class</span>`
                : "";

        examMeta.innerHTML = `
            <div><strong>Year:</strong> ${escapeHtml(year ? year.yearName : exam.academicYearId)}</div>
            <div><strong>Period:</strong> ${escapeHtml(period ? period.periodName : exam.academicPeriodId)}</div>
            <div><strong>Class:</strong> ${escapeHtml(unit ? formatUnitLabel(unit) : "All / Unassigned")}</div>
            <div><strong>Subject:</strong> ${escapeHtml(subject ? formatSubjectLabel(subject) : exam.subjectId)} ${subjectNote}</div>
            <div><strong>Marks:</strong> Pass ${escapeHtml(String(exam.passMark))} / Max ${escapeHtml(String(exam.totalMarks))}</div>
            <div><strong>Exam Status:</strong> <span class="badge badge-info">${escapeHtml(exam.status)}</span></div>
        `;
    }

    function renderRosterTable() {
        const comp = getSelectedComponent();
        const maxMarks = comp?.maximumMarks ?? getSelectedExam()?.totalMarks ?? 100;
        rosterBadge.textContent = `${state.currentRoster.length} student${state.currentRoster.length === 1 ? "" : "s"}`;

        if (state.currentRoster.length === 0) {
            rosterContainer.innerHTML = `
                <div class="empty-state">
                    No active student enrollments found for this examination's class and academic year. Enroll students into this class before entering marks.
                </div>
            `;
            return;
        }

        rosterContainer.innerHTML = `
            <div class="table-responsive">
                <table class="data-table">
                    <thead>
                        <tr>
                            <th>#</th>
                            <th>Admission No.</th>
                            <th>Student Name</th>
                            <th>Roll No.</th>
                            <th>Marks Obtained (0 – ${escapeHtml(String(maxMarks))})</th>
                            <th>Remarks</th>
                            <th>Entry Status</th>
                            <th>Action</th>
                        </tr>
                    </thead>
                    <tbody>
                        ${state.currentRoster.map(({ student, enrollment }, idx) => {
                            const rec = state.enteredMarks.get(enrollment.id) || { marksObtained: "", remarks: "", resultId: null, status: "NOT_ENTERED" };
                            const isApproved = rec.status === "APPROVED";
                            const badgeClass = isApproved ? "badge-success" : rec.status === "DRAFT" ? "badge-warning" : "badge-info";
                            const badgeLabel = isApproved ? "APPROVED" : rec.status === "DRAFT" ? "DRAFT" : "Pending Entry";

                            return `
                                <tr>
                                    <td>${idx + 1}</td>
                                    <td><strong>${escapeHtml(student.admissionNumber)}</strong></td>
                                    <td>${escapeHtml(student.firstName)} ${escapeHtml(student.lastName)}</td>
                                    <td>${escapeHtml(enrollment.rollNumber || "-")}</td>
                                    <td>
                                        <input
                                            type="number"
                                            class="form-control marks-score-input"
                                            min="0"
                                            max="${escapeHtml(String(maxMarks))}"
                                            step="0.5"
                                            placeholder="0 - ${escapeHtml(String(maxMarks))}"
                                            value="${escapeHtml(String(rec.marksObtained ?? ""))}"
                                            data-marks-enrollment="${escapeHtml(enrollment.id)}"
                                            ${isApproved ? "disabled" : ""}
                                        >
                                    </td>
                                    <td>
                                        <input
                                            type="text"
                                            class="form-control marks-remark-input"
                                            maxlength="255"
                                            placeholder="Optional remark..."
                                            value="${escapeHtml(rec.remarks || "")}"
                                            data-remark-enrollment="${escapeHtml(enrollment.id)}"
                                            ${isApproved ? "disabled" : ""}
                                        >
                                    </td>
                                    <td><span class="badge ${badgeClass}">${badgeLabel}</span></td>
                                    <td>
                                        ${rec.status === "DRAFT" && rec.resultId
                                            ? `<button type="button" class="btn btn-success btn-sm" data-approve-result="${escapeHtml(rec.resultId)}" data-approve-enrollment="${escapeHtml(enrollment.id)}">Approve</button>`
                                            : isApproved
                                                ? `<span style="font-size:0.8rem;color:#1b5e20;font-weight:600;">Ready</span>`
                                                : `<span style="font-size:0.8rem;color:#5b708b;">-</span>`}
                                    </td>
                                </tr>
                            `;
                        }).join("")}
                    </tbody>
                </table>
            </div>
        `;

        rosterContainer.querySelectorAll("input[data-marks-enrollment]").forEach((input) => {
            input.addEventListener("input", () => {
                const enId = input.dataset.marksEnrollment;
                const current = state.enteredMarks.get(enId) || { marksObtained: "", remarks: "", resultId: null, status: "NOT_ENTERED" };
                current.marksObtained = input.value;
                state.enteredMarks.set(enId, current);
            });
        });

        rosterContainer.querySelectorAll("input[data-remark-enrollment]").forEach((input) => {
            input.addEventListener("input", () => {
                const enId = input.dataset.remarkEnrollment;
                const current = state.enteredMarks.get(enId) || { marksObtained: "", remarks: "", resultId: null, status: "NOT_ENTERED" };
                current.remarks = input.value;
                state.enteredMarks.set(enId, current);
            });
        });

        rosterContainer.querySelectorAll("button[data-approve-result]").forEach((btn) => {
            btn.addEventListener("click", async () => {
                const resultId = btn.dataset.approveResult;
                const enId = btn.dataset.approveEnrollment;
                btn.disabled = true;
                try {
                    const res = await apiRequest(`/assessment-results/${resultId}/approve`, { method: "POST" });
                    const current = state.enteredMarks.get(enId) || {};
                    current.status = res.data.status;
                    state.enteredMarks.set(enId, current);
                    showToast("Marks approved!", "success");
                    renderRosterTable();
                    updateKpisAndButtons();
                } catch (err) {
                    btn.disabled = false;
                    showBanner("error", `Failed to approve marks: ${err.message}`);
                    showToast(err.message, "error");
                }
            });
        });
    }

    async function handleSaveMarks(autoApprove) {
        const exam = getSelectedExam();
        const comp = getSelectedComponent();
        if (!exam) {
            showBanner("error", "Please select an examination first.");
            return;
        }
        if (!comp) {
            showBanner("error", "Please create or select an Assessment Component first (click Setup Scheme / Component above).");
            setupDrawer.style.display = "block";
            return;
        }

        const maxMarks = Number(comp.maximumMarks);
        const toSubmit = [];
        for (const { student, enrollment } of state.currentRoster) {
            const rec = state.enteredMarks.get(enrollment.id);
            if (!rec || rec.status === "APPROVED") continue;
            const raw = String(rec.marksObtained ?? "").trim();
            if (raw === "") continue;

            const numeric = Number(raw);
            if (!Number.isFinite(numeric) || numeric < 0 || numeric > maxMarks) {
                showBanner("error", `Invalid marks for ${student.firstName} ${student.lastName}: must be between 0 and ${maxMarks}.`);
                return;
            }
            toSubmit.push({ student, enrollment, marksObtained: numeric, remarks: (rec.remarks || "").trim() || null });
        }

        if (toSubmit.length === 0) {
            showBanner("warning", "Enter marks for at least one unapproved student before saving.");
            return;
        }

        state.isBusy = true;
        updateKpisAndButtons();
        showBanner("info", autoApprove ? "Saving and approving student marks..." : "Saving draft student marks...");

        let savedCount = 0;
        let approvedCount = 0;
        const errors = [];

        for (const item of toSubmit) {
            try {
                const enterRes = await apiRequest("/assessment-results", {
                    method: "POST",
                    body: JSON.stringify({
                        enrollmentId: item.enrollment.id,
                        assessmentComponentId: comp.id,
                        examinationId: exam.id,
                        marksObtained: item.marksObtained,
                        remarks: item.remarks
                    })
                });
                const saved = enterRes.data;
                savedCount++;

                let finalStatus = saved.status;
                if (autoApprove) {
                    const approveRes = await apiRequest(`/assessment-results/${saved.id}/approve`, { method: "POST" });
                    finalStatus = approveRes.data.status;
                    approvedCount++;
                }

                state.enteredMarks.set(item.enrollment.id, {
                    marksObtained: saved.marksObtained,
                    remarks: saved.remarks || "",
                    resultId: saved.id,
                    status: finalStatus
                });
            } catch (err) {
                errors.push(`${item.student.firstName} ${item.student.lastName}: ${err.message}`);
            }
        }

        state.isBusy = false;
        renderRosterTable();
        updateKpisAndButtons();

        if (errors.length > 0) {
            showBanner("error", `Saved ${savedCount} mark(s) with errors: ${errors.join(" | ")}`);
            showToast("Some marks failed to save", "error");
        } else {
            const msg = autoApprove
                ? `Saved and approved marks for ${approvedCount} student(s). You can now click Calculate Results.`
                : `Saved draft marks for ${savedCount} student(s). Approve them before calculating results.`;
            showBanner("success", msg);
            showToast(autoApprove ? "Marks saved & approved!" : "Draft marks saved!", "success");
        }
    }

    async function handleCalculateResults() {
        const exam = getSelectedExam();
        const scheme = getSelectedScheme();
        if (!exam || !scheme) {
            showBanner("error", "Select an Examination and a Grading Scheme first.");
            return;
        }
        const bands = state.bandsByScheme.get(scheme.id) || [];
        if (bands.length === 0) {
            showBanner("error", "The selected Grading Scheme has no grade boundaries. Add grade bands under Setup first.");
            setupDrawer.style.display = "block";
            return;
        }

        state.isBusy = true;
        updateKpisAndButtons();
        showBanner("info", "Running backend automated grading engine...");

        let calculatedCount = 0;
        const skipped = [];

        for (const { student, enrollment } of state.currentRoster) {
            try {
                await apiRequest("/results/calculate", {
                    method: "POST",
                    body: JSON.stringify({
                        enrollmentId: enrollment.id,
                        subjectId: exam.subjectId,
                        academicPeriodId: exam.academicPeriodId,
                        gradingSchemeId: scheme.id
                    })
                });
                calculatedCount++;
            } catch (err) {
                skipped.push(`${student.firstName} ${student.lastName}: ${err.message}`);
            }
        }

        await loadPeriodResults(exam.academicPeriodId);
        state.isBusy = false;
        updateKpisAndButtons();

        if (calculatedCount === 0) {
            showBanner("error", `No results were calculated. ${skipped.join(" | ")}`);
            showToast("Result calculation failed", "error");
        } else if (skipped.length > 0) {
            showBanner("warning", `Calculated ${calculatedCount} result(s). Skipped: ${skipped.join(" | ")}`);
            showToast(`Calculated ${calculatedCount} result(s)`, "info");
        } else {
            showBanner("success", `Automated grading completed for ${calculatedCount} student(s). Results refreshed below.`);
            showToast("Results calculated successfully!", "success");
        }
    }

    async function loadPeriodResults(academicPeriodId) {
        if (!academicPeriodId) {
            resultsContainer.innerHTML = `<div class="empty-state">No academic period associated with selected examination.</div>`;
            return;
        }
        resultsContainer.innerHTML = `<div class="empty-state">Loading calculated results from server...</div>`;
        try {
            const res = await apiRequest(`/results?academicPeriodId=${encodeURIComponent(academicPeriodId)}`);
            state.periodResults = res.data || [];
            renderResultsTable();
            updateKpisAndButtons();
        } catch (err) {
            resultsContainer.innerHTML = `<div class="marks-alert error" role="alert">Failed to load results history: ${escapeHtml(err.message)}</div>`;
        }
    }

    function renderResultsTable() {
        const exam = getSelectedExam();
        const rows = getFilteredExamResults();

        if (rows.length === 0) {
            resultsContainer.innerHTML = `
                <div class="empty-state">
                    No calculated results recorded yet for this examination. Enter &amp; approve marks above, then click <strong>Calculate Results</strong>.
                </div>
            `;
            return;
        }

        // Derive pass percentage strictly from the selected examination's backend passMark / totalMarks (if matching subject)
        const examPassPct = (exam && Number(exam.totalMarks) > 0 && exam.passMark != null)
            ? (Number(exam.passMark) / Number(exam.totalMarks)) * 100
            : null;

        resultsContainer.innerHTML = `
            <div class="table-responsive">
                <table class="data-table">
                    <thead>
                        <tr>
                            <th>Admission No.</th>
                            <th>Student Name</th>
                            <th>Subject</th>
                            <th>Total Score</th>
                            <th>Grade</th>
                            <th>Points</th>
                            <th>Pass / Fail</th>
                            <th>Remarks</th>
                            <th>Status</th>
                            <th>Calculated At</th>
                            <th>Actions</th>
                        </tr>
                    </thead>
                    <tbody>
                        ${rows.map((r) => {
                            const student = state.studentByEnrollmentId.get(r.enrollmentId);
                            const subject = state.subjectMap.get(r.subjectId);
                            const scoreNum = Number(r.totalScore);
                            let passCell = `<span class="badge badge-info">-</span>`;
                            if (exam && r.subjectId === exam.subjectId && examPassPct !== null && Number.isFinite(scoreNum)) {
                                const passed = scoreNum >= examPassPct;
                                passCell = passed
                                    ? `<span class="badge badge-success">PASS</span>`
                                    : `<span class="badge badge-danger">FAIL</span>`;
                            }
                            const statusBadge = r.status === "PUBLISHED" ? "badge-success" : "badge-warning";

                            return `
                                <tr>
                                    <td><strong>${escapeHtml(student ? student.admissionNumber : r.enrollmentId.slice(0, 8))}</strong></td>
                                    <td>${escapeHtml(student ? `${student.firstName} ${student.lastName}` : "Enrolled Student")}</td>
                                    <td>${escapeHtml(subject ? formatSubjectLabel(subject) : r.subjectId)}</td>
                                    <td><strong>${escapeHtml(String(r.totalScore))}%</strong></td>
                                    <td><span class="badge badge-info">${escapeHtml(r.gradeLabel || "-")}</span></td>
                                    <td>${r.gradePoints != null ? escapeHtml(String(r.gradePoints)) : "-"}</td>
                                    <td>${passCell}</td>
                                    <td>${escapeHtml(r.remarks || "-")}</td>
                                    <td><span class="badge ${statusBadge}">${escapeHtml(r.status)} (v${escapeHtml(String(r.calculationVersion))})</span></td>
                                    <td>${escapeHtml(formatDateTime(r.calculatedAt))}</td>
                                    <td>
                                        <div class="marks-row-actions">
                                            ${r.status !== "PUBLISHED"
                                                ? `<button type="button" class="btn btn-success btn-sm" data-publish-result="${escapeHtml(r.id)}">Publish</button>`
                                                : `<span style="font-size:0.8rem;color:#1b5e20;font-weight:600;">Published</span>`}
                                        </div>
                                    </td>
                                </tr>
                            `;
                        }).join("")}
                    </tbody>
                </table>
            </div>
        `;

        resultsContainer.querySelectorAll("button[data-publish-result]").forEach((btn) => {
            btn.addEventListener("click", () => {
                const resultId = btn.dataset.publishResult;
                showModal({
                    type: "info",
                    title: "Publish Calculated Result",
                    message: "Publish this calculated result to the Student Portal?",
                    confirmText: "Publish",
                    cancelText: "Cancel",
                    onConfirm: async () => {
                        try {
                            await apiRequest(`/results/${resultId}/publish`, { method: "POST" });
                            showToast("Result published!", "success");
                            if (exam) await loadPeriodResults(exam.academicPeriodId);
                        } catch (err) {
                            showBanner("error", `Failed to publish result: ${err.message}`);
                            showToast(err.message, "error");
                        }
                    }
                });
            });
        });
    }

    compForm.addEventListener("submit", async (e) => {
        e.preventDefault();
        const exam = getSelectedExam();
        if (!exam) {
            showBanner("error", "Select an examination before creating an assessment component.");
            return;
        }
        createCompBtn.disabled = true;
        try {
            const res = await apiRequest("/assessment-components", {
                method: "POST",
                body: JSON.stringify({
                    subjectId: exam.subjectId,
                    academicPeriodId: exam.academicPeriodId,
                    componentName: compNameInput.value.trim(),
                    weightingPercentage: Number(compWeightInput.value),
                    maximumMarks: Number(compMaxInput.value)
                })
            });
            const created = res.data;
            const updatedList = [created, ...readCachedComponents(institutionId, exam.subjectId, exam.academicPeriodId)];
            writeCachedComponents(institutionId, exam.subjectId, exam.academicPeriodId, updatedList);
            renderComponentDropdown();
            componentSelect.value = created.id;
            renderRosterTable();
            updateKpisAndButtons();
            showBanner("success", `Assessment component "${created.componentName}" created (Max ${created.maximumMarks}, Weight ${created.weightingPercentage}%).`);
            showToast("Assessment component created!", "success");
        } catch (err) {
            showBanner("error", `Failed to create component: ${err.message}`);
            showToast(err.message, "error");
        } finally {
            createCompBtn.disabled = false;
        }
    });

    schemeForm.addEventListener("submit", async (e) => {
        e.preventDefault();
        createSchemeBtn.disabled = true;
        try {
            const res = await apiRequest("/grading-schemes", {
                method: "POST",
                body: JSON.stringify({
                    schemeName: schemeNameInput.value.trim(),
                    academicLevel: schemeLevelInput.value.trim() || null
                })
            });
            const created = res.data;
            state.schemes = [created, ...state.schemes];
            renderSchemeDropdown(created.id);
            await loadSchemeBands(created.id);
            updateKpisAndButtons();
            schemeForm.reset();
            showBanner("success", `Grading scheme "${created.schemeName}" created. Now add non-overlapping grade bands below.`);
            showToast("Grading scheme created!", "success");
        } catch (err) {
            showBanner("error", `Failed to create grading scheme: ${err.message}`);
            showToast(err.message, "error");
        } finally {
            createSchemeBtn.disabled = false;
        }
    });

    bandForm.addEventListener("submit", async (e) => {
        e.preventDefault();
        const scheme = getSelectedScheme();
        if (!scheme) {
            showBanner("error", "Create or select a Grading Scheme before adding grade bands.");
            return;
        }
        addBandBtn.disabled = true;
        try {
            const pointsRaw = bandPointsInput.value.trim();
            await apiRequest(`/grading-schemes/${scheme.id}/bands`, {
                method: "POST",
                body: JSON.stringify({
                    gradeLabel: bandLabelInput.value.trim(),
                    minimumPercentage: Number(bandMinInput.value),
                    maximumPercentage: Number(bandMaxInput.value),
                    gradePoints: pointsRaw !== "" ? Number(pointsRaw) : null,
                    gradeDescription: bandDescInput.value.trim() || null
                })
            });
            bandForm.reset();
            await loadSchemeBands(scheme.id);
            updateKpisAndButtons();
            showBanner("success", `Grade band added to "${scheme.schemeName}".`);
            showToast("Grade band added!", "success");
        } catch (err) {
            showBanner("error", `Failed to add grade band: ${err.message}`);
            showToast(err.message, "error");
        } finally {
            addBandBtn.disabled = false;
        }
    });

    function renderSchemeDropdown(selectedId = null) {
        if (state.schemes.length === 0) {
            schemeSelect.innerHTML = `<option value="">No grading schemes configured — open Setup above</option>`;
            return;
        }
        const chosen = selectedId || state.schemes[0].id;
        schemeSelect.innerHTML = state.schemes.map((s) => `
            <option value="${escapeHtml(s.id)}" ${s.id === chosen ? "selected" : ""}>
                ${escapeHtml(s.schemeName)}${s.academicLevel ? ` (${escapeHtml(s.academicLevel)})` : ""}
            </option>
        `).join("");
    }

    async function bootstrapData() {
        state.isBusy = true;
        updateKpisAndButtons();
        showBanner("", "");

        try {
            const [examsRes, yearsRes, periodsRes, unitsRes, subjectsRes, schemesRes] = await Promise.all([
                apiRequest("/examinations"),
                apiRequest("/academic-years"),
                apiRequest("/academic-periods"),
                apiRequest("/academic-units"),
                apiRequest("/subjects"),
                apiRequest("/grading-schemes"),
                loadStudentsAndEnrollments()
            ]);

            state.yearMap.clear();
            (yearsRes.data || []).forEach((y) => state.yearMap.set(y.id, y));

            state.periodMap.clear();
            (periodsRes.data || []).forEach((p) => state.periodMap.set(p.id, p));

            state.unitMap.clear();
            (unitsRes.data || []).forEach((u) => state.unitMap.set(u.id, u));

            state.subjectMap.clear();
            (subjectsRes.data || []).forEach((s) => state.subjectMap.set(s.id, s));

            state.schemes = schemesRes.data || [];
            renderSchemeDropdown();
            if (state.schemes.length > 0) {
                await loadSchemeBands(state.schemes[0].id);
            } else {
                bandsStrip.innerHTML = `<div class="marks-alert warning" role="status">No grading scheme configured yet. Click <strong>Setup Scheme / Component</strong> to create one.</div>`;
            }

            state.examinations = (examsRes.data || []).filter((e) => e.status !== "CANCELLED");
            state.examMap.clear();
            state.examinations.forEach((e) => state.examMap.set(e.id, e));

            if (state.examinations.length === 0) {
                examSelect.innerHTML = `<option value="">No active examinations found — create one under Examinations</option>`;
                showBanner("warning", "No active examinations exist yet for your school. Create an examination first under Examinations.");
            } else {
                examSelect.innerHTML = state.examinations.map((ex, idx) => {
                    const unit = state.unitMap.get(ex.academicUnitId);
                    const sub = state.subjectMap.get(ex.subjectId);
                    const detail = [unit?.unitCode, sub?.subjectCode].filter(Boolean).join(" • ");
                    return `
                        <option value="${escapeHtml(ex.id)}" ${idx === 0 ? "selected" : ""}>
                            ${escapeHtml(ex.examinationName)}${detail ? ` (${escapeHtml(detail)})` : ""} [${escapeHtml(ex.status)}]
                        </option>
                    `;
                }).join("");
            }

            await loadExamContextAndRoster();
        } catch (err) {
            showBanner("error", `Failed to initialize Marks & Grading module: ${err.message}`);
            rosterContainer.innerHTML = `<div class="empty-state">Unable to load marks entry data from server.</div>`;
        } finally {
            state.isBusy = false;
            updateKpisAndButtons();
        }
    }

    examSelect.addEventListener("change", () => loadExamContextAndRoster());
    componentSelect.addEventListener("change", () => {
        state.enteredMarks.clear();
        renderRosterTable();
        updateKpisAndButtons();
    });
    schemeSelect.addEventListener("change", async () => {
        await loadSchemeBands(schemeSelect.value);
        updateKpisAndButtons();
    });
    toggleSetupBtn.addEventListener("click", () => {
        setupDrawer.style.display = setupDrawer.style.display === "none" ? "block" : "none";
    });
    saveDraftBtn.addEventListener("click", () => handleSaveMarks(false));
    saveApproveBtn.addEventListener("click", () => handleSaveMarks(true));
    calculateAllBtn.addEventListener("click", () => handleCalculateResults());
    showAllPeriodCheckbox.addEventListener("change", () => {
        renderResultsTable();
        updateKpisAndButtons();
    });
    refreshBtn.addEventListener("click", () => bootstrapData());
    refreshResultsBtn.addEventListener("click", () => {
        const exam = getSelectedExam();
        if (exam) loadPeriodResults(exam.academicPeriodId);
    });

    bootstrapData();
}
