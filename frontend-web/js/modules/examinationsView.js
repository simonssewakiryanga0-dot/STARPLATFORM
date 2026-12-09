import { apiRequest } from "../core/apiClient.js";
import { authStore } from "../core/authStore.js";
import { escapeHtml, showModal } from "../components/modal.js";
import { showToast } from "../components/toast.js";

const EXAM_TYPES = [
    { value: "TERM_EXAM", label: "Term Examination" },
    { value: "MID_TERM", label: "Mid-Term Exam" },
    { value: "FINAL_EXAM", label: "Final Examination" },
    { value: "MOCK", label: "Mock Examination" },
    { value: "QUIZ", label: "Quiz / Assessment" },
    { value: "PRACTICAL", label: "Practical Examination" }
];

function todayIsoDate() {
    const now = new Date();
    const y = now.getFullYear();
    const m = String(now.getMonth() + 1).padStart(2, "0");
    const d = String(now.getDate()).padStart(2, "0");
    return `${y}-${m}-${d}`;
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
    if (!iso) return "Not scheduled";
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

function statusBadgeClass(status) {
    switch (status) {
        case "PUBLISHED": return "badge-success";
        case "SCHEDULED": return "badge-info";
        case "ACTIVE":    return "badge-warning";
        case "COMPLETED": return "badge-success";
        case "CANCELLED": return "badge-danger";
        default:          return "badge-info";
    }
}

/**
 * Interactive School Admin Examinations Module.
 * Uses ONLY verified existing Spring Boot REST endpoints under /api/v1:
 *  - GET  /api/v1/academic-years
 *  - GET  /api/v1/academic-periods?academicYearId={id}
 *  - GET  /api/v1/academic-units
 *  - GET  /api/v1/subjects
 *  - GET  /api/v1/examinations
 *  - POST /api/v1/examinations
 *  - POST /api/v1/examinations/{id}/publish
 *  - POST /api/v1/examinations/{id}/cancel
 */
export async function renderExamsView() {
    const user = authStore.getUser();
    const schoolName = user?.institution?.name || "Your School";

    if (authStore.isDemoMode() || !authStore.getAccessToken()) {
        return {
            html: `
                <section class="hero-banner">
                    <div>
                        <h2>Examination Management — ${escapeHtml(schoolName)}</h2>
                        <p>Schedule physical and online examinations with automatic class time-conflict prevention.</p>
                    </div>
                </section>
                <div class="glass-card">
                    <div class="card-header"><h3>Live Backend Login Required</h3></div>
                    <div class="card-body">
                        <div class="exam-alert warning" role="alert">
                            Sign in with a live School Admin account connected to the Spring Boot backend to create, view, publish, or cancel examinations for your school.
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
                    <h2>Examination Management</h2>
                    <p>Create, schedule, publish, and cancel examinations for ${escapeHtml(schoolName)} (strictly isolated to your institution).</p>
                </div>
                <button type="button" class="btn btn-ghost" id="exam-refresh-btn">🔄 Refresh</button>
            </section>

            <section class="kpi-grid" aria-live="polite">
                <div class="kpi-card blue"><div class="kpi-icon">📝</div><div><div class="kpi-value" id="exam-kpi-total">0</div><div class="kpi-label">Total Examinations</div></div></div>
                <div class="kpi-card purple"><div class="kpi-icon">📅</div><div><div class="kpi-value" id="exam-kpi-scheduled">0</div><div class="kpi-label">Scheduled / Draft</div></div></div>
                <div class="kpi-card green"><div class="kpi-icon">✅</div><div><div class="kpi-value" id="exam-kpi-published">0</div><div class="kpi-label">Published</div></div></div>
                <div class="kpi-card red"><div class="kpi-icon">🚫</div><div><div class="kpi-value" id="exam-kpi-cancelled">0</div><div class="kpi-label">Cancelled</div></div></div>
            </section>

            <div class="glass-card">
                <div class="card-header">
                    <h3>➕ Create &amp; Schedule Examination</h3>
                    <span class="badge badge-info" id="exam-form-badge">Live Backend</span>
                </div>
                <div class="card-body">
                    <div id="exam-banner-area"></div>

                    <form id="exam-create-form" class="form-grid" novalidate>
                        <div class="form-group">
                            <label class="form-label" for="exam-year">Academic Year <span class="req">*</span></label>
                            <select class="form-control" id="exam-year" name="academicYearId" required>
                                <option value="">Loading academic years...</option>
                            </select>
                        </div>

                        <div class="form-group">
                            <label class="form-label" for="exam-period">Academic Period / Term <span class="req">*</span></label>
                            <select class="form-control" id="exam-period" name="academicPeriodId" required>
                                <option value="">Select academic year first...</option>
                            </select>
                        </div>

                        <div class="form-group">
                            <label class="form-label" for="exam-unit">Class / Academic Unit</label>
                            <select class="form-control" id="exam-unit" name="academicUnitId">
                                <option value="">Loading classes...</option>
                            </select>
                        </div>

                        <div class="form-group">
                            <label class="form-label" for="exam-subject">Subject <span class="req">*</span></label>
                            <select class="form-control" id="exam-subject" name="subjectId" required>
                                <option value="">Loading subjects...</option>
                            </select>
                        </div>

                        <div class="form-group full-width">
                            <label class="form-label" for="exam-name">Examination Name <span class="req">*</span></label>
                            <input class="form-control" id="exam-name" name="examinationName" maxlength="200" required placeholder="e.g. Term 1 Mathematics End-of-Term Exam">
                        </div>

                        <div class="form-group">
                            <label class="form-label" for="exam-type">Examination Type <span class="req">*</span></label>
                            <select class="form-control" id="exam-type" name="examinationType" required>
                                ${EXAM_TYPES.map((t) => `<option value="${t.value}">${escapeHtml(t.label)}</option>`).join("")}
                            </select>
                        </div>

                        <div class="form-group">
                            <label class="form-label" for="exam-mode">Examination Mode <span class="req">*</span></label>
                            <select class="form-control" id="exam-mode" name="examinationMode" required>
                                <option value="PHYSICAL">Physical (Paper / Hall)</option>
                                <option value="ONLINE">Online (Digital)</option>
                            </select>
                        </div>

                        <div class="form-group">
                            <label class="form-label" for="exam-total-marks">Maximum Marks <span class="req">*</span></label>
                            <input class="form-control" type="number" id="exam-total-marks" name="totalMarks" min="1" step="0.5" value="100" required>
                        </div>

                        <div class="form-group">
                            <label class="form-label" for="exam-pass-mark">Pass Mark <span class="req">*</span></label>
                            <input class="form-control" type="number" id="exam-pass-mark" name="passMark" min="0" step="0.5" value="50" required>
                        </div>

                        <div class="form-group">
                            <label class="form-label" for="exam-date">Examination Date</label>
                            <input class="form-control" type="date" id="exam-date" name="examDate" value="${todayIsoDate()}">
                        </div>

                        <div class="form-group">
                            <label class="form-label" for="exam-venue">Venue / Room</label>
                            <input class="form-control" type="text" id="exam-venue" name="venue" maxlength="150" placeholder="e.g. Main Examination Hall">
                        </div>

                        <div class="form-group">
                            <label class="form-label" for="exam-start-time">Start Time</label>
                            <input class="form-control" type="time" id="exam-start-time" name="startTime" value="09:00">
                        </div>

                        <div class="form-group">
                            <label class="form-label" for="exam-end-time">End Time</label>
                            <input class="form-control" type="time" id="exam-end-time" name="endTime" value="11:00">
                        </div>

                        <div class="form-group">
                            <label class="form-label" for="exam-duration">Duration (Minutes)</label>
                            <input class="form-control" type="number" id="exam-duration" name="durationMinutes" min="1" value="120">
                        </div>

                        <div class="form-group full-width">
                            <label class="form-label" for="exam-instructions">Instructions (Optional)</label>
                            <textarea class="form-control" id="exam-instructions" name="instructions" rows="2" placeholder="Enter candidate instructions or permitted materials..."></textarea>
                        </div>

                        <div class="form-actions full-width">
                            <button type="submit" class="btn btn-primary" id="exam-submit-btn">💾 Create Examination</button>
                            <button type="reset" class="btn btn-ghost" id="exam-reset-btn">🔄 Reset Form</button>
                        </div>
                    </form>
                </div>
            </div>

            <div class="glass-card" id="exam-detail-card" style="display:none;">
                <div class="card-header">
                    <h3 id="exam-detail-title">🔍 Examination Details</h3>
                    <button type="button" class="btn btn-ghost btn-sm" id="exam-close-detail-btn">✕ Close</button>
                </div>
                <div class="card-body" id="exam-detail-body"></div>
            </div>

            <div class="glass-card">
                <div class="card-header">
                    <h3>📋 School Examinations</h3>
                    <span class="badge badge-info" id="exam-count-badge">0 exams</span>
                </div>
                <div class="card-body">
                    <div class="toolbar">
                        <div class="toolbar-filters">
                            <input type="search" class="form-control" id="exam-search" placeholder="Search by exam name, type, or venue..." style="max-width:280px;">
                            <select class="form-control" id="exam-filter-status" style="max-width:180px;">
                                <option value="">All Statuses</option>
                                <option value="DRAFT">Draft</option>
                                <option value="SCHEDULED">Scheduled</option>
                                <option value="ACTIVE">Active</option>
                                <option value="PUBLISHED">Published</option>
                                <option value="COMPLETED">Completed</option>
                                <option value="CANCELLED">Cancelled</option>
                            </select>
                            <select class="form-control" id="exam-filter-unit" style="max-width:220px;">
                                <option value="">All Classes</option>
                            </select>
                        </div>
                    </div>

                    <div id="exam-list-container">
                        <div class="empty-state">Loading examinations from server...</div>
                    </div>
                </div>
            </div>
        `,
        bind: (root) => {
            initExaminationsController(root);
        }
    };
}

function initExaminationsController(root) {
    const yearSelect = root.querySelector("#exam-year");
    const periodSelect = root.querySelector("#exam-period");
    const unitSelect = root.querySelector("#exam-unit");
    const subjectSelect = root.querySelector("#exam-subject");
    const nameInput = root.querySelector("#exam-name");
    const typeSelect = root.querySelector("#exam-type");
    const modeSelect = root.querySelector("#exam-mode");
    const totalMarksInput = root.querySelector("#exam-total-marks");
    const passMarkInput = root.querySelector("#exam-pass-mark");
    const dateInput = root.querySelector("#exam-date");
    const startTimeInput = root.querySelector("#exam-start-time");
    const endTimeInput = root.querySelector("#exam-end-time");
    const durationInput = root.querySelector("#exam-duration");
    const venueInput = root.querySelector("#exam-venue");
    const instructionsInput = root.querySelector("#exam-instructions");

    const createForm = root.querySelector("#exam-create-form");
    const submitBtn = root.querySelector("#exam-submit-btn");
    const refreshBtn = root.querySelector("#exam-refresh-btn");
    const bannerArea = root.querySelector("#exam-banner-area");
    const listContainer = root.querySelector("#exam-list-container");
    const countBadge = root.querySelector("#exam-count-badge");
    const searchInput = root.querySelector("#exam-search");
    const statusFilter = root.querySelector("#exam-filter-status");
    const unitFilter = root.querySelector("#exam-filter-unit");

    const detailCard = root.querySelector("#exam-detail-card");
    const detailTitle = root.querySelector("#exam-detail-title");
    const detailBody = root.querySelector("#exam-detail-body");
    const closeDetailBtn = root.querySelector("#exam-close-detail-btn");

    const kpiTotal = root.querySelector("#exam-kpi-total");
    const kpiScheduled = root.querySelector("#exam-kpi-scheduled");
    const kpiPublished = root.querySelector("#exam-kpi-published");
    const kpiCancelled = root.querySelector("#exam-kpi-cancelled");

    const state = {
        years: [],
        yearMap: new Map(),
        periodsByYear: new Map(),
        periodMap: new Map(),
        units: [],
        unitMap: new Map(),
        subjects: [],
        subjectMap: new Map(),
        examinations: [],
        selectedExamId: null,
        isLoading: false,
        isSubmitting: false
    };

    function showBanner(type, message) {
        if (!message) {
            bannerArea.innerHTML = "";
            return;
        }
        const role = type === "error" || type === "warning" ? "alert" : "status";
        bannerArea.innerHTML = `<div class="exam-alert ${type}" role="${role}">${escapeHtml(message)}</div>`;
    }

    function updateKpis() {
        const list = state.examinations;
        kpiTotal.textContent = String(list.length);
        kpiScheduled.textContent = String(list.filter((e) => e.status === "SCHEDULED" || e.status === "DRAFT").length);
        kpiPublished.textContent = String(list.filter((e) => e.status === "PUBLISHED").length);
        kpiCancelled.textContent = String(list.filter((e) => e.status === "CANCELLED").length);
    }

    function syncDurationFromTimes() {
        if (!dateInput.value || !startTimeInput.value || !endTimeInput.value) return;
        const start = new Date(`${dateInput.value}T${startTimeInput.value}:00`);
        const end = new Date(`${dateInput.value}T${endTimeInput.value}:00`);
        if (!Number.isNaN(start.getTime()) && !Number.isNaN(end.getTime()) && end > start) {
            durationInput.value = String(Math.round((end.getTime() - start.getTime()) / 60000));
        }
    }

    async function loadPeriodsForYear(yearId) {
        if (!yearId) {
            periodSelect.innerHTML = `<option value="">Select academic year first...</option>`;
            return;
        }
        periodSelect.innerHTML = `<option value="">Loading periods...</option>`;
        try {
            let periods = state.periodsByYear.get(yearId);
            if (!periods) {
                const res = await apiRequest(`/academic-periods?academicYearId=${encodeURIComponent(yearId)}`);
                periods = res.data || [];
                state.periodsByYear.set(yearId, periods);
                periods.forEach((p) => state.periodMap.set(p.id, p));
            }
            if (periods.length === 0) {
                periodSelect.innerHTML = `<option value="">No academic periods/terms configured for this year</option>`;
            } else {
                const active = periods.find((p) => p.status === "ACTIVE") || periods[0];
                periodSelect.innerHTML = periods.map((p) => `
                    <option value="${escapeHtml(p.id)}" ${p.id === active.id ? "selected" : ""}>
                        ${escapeHtml(p.periodName)} (${escapeHtml(p.periodType)} • ${escapeHtml(p.status)})
                    </option>
                `).join("");
            }
        } catch (err) {
            periodSelect.innerHTML = `<option value="">Failed to load periods</option>`;
            showToast(err.message, "error");
        }
    }

    async function loadExaminations() {
        listContainer.innerHTML = `<div class="empty-state">Loading examinations from server...</div>`;
        try {
            const res = await apiRequest("/examinations");
            state.examinations = res.data || [];
            updateKpis();
            renderExaminationsTable();

            if (state.selectedExamId) {
                const updated = state.examinations.find((e) => e.id === state.selectedExamId);
                if (updated) {
                    renderExamDetail(updated);
                } else {
                    detailCard.style.display = "none";
                    state.selectedExamId = null;
                }
            }
        } catch (err) {
            listContainer.innerHTML = `<div class="exam-alert error" role="alert">Failed to load examinations: ${escapeHtml(err.message)}</div>`;
        }
    }

    function renderExamDetail(exam) {
        state.selectedExamId = exam.id;
        const year = state.yearMap.get(exam.academicYearId);
        const period = state.periodMap.get(exam.academicPeriodId);
        const unit = state.unitMap.get(exam.academicUnitId);
        const subject = state.subjectMap.get(exam.subjectId);

        detailTitle.textContent = `🔍 ${exam.examinationName}`;
        detailBody.innerHTML = `
            <div class="exam-detail-grid">
                <div><strong>Status:</strong> <span class="badge ${statusBadgeClass(exam.status)}">${escapeHtml(exam.status)}</span></div>
                <div><strong>Type / Mode:</strong> ${escapeHtml(exam.examinationType)} (${escapeHtml(exam.examinationMode)})</div>
                <div><strong>Academic Year:</strong> ${escapeHtml(year ? year.yearName : exam.academicYearId)}</div>
                <div><strong>Academic Period:</strong> ${escapeHtml(period ? period.periodName : exam.academicPeriodId)}</div>
                <div><strong>Class / Unit:</strong> ${escapeHtml(unit ? formatUnitLabel(unit) : "All Classes / Unassigned")}</div>
                <div><strong>Subject:</strong> ${escapeHtml(subject ? formatSubjectLabel(subject) : exam.subjectId)}</div>
                <div><strong>Maximum Marks:</strong> ${escapeHtml(String(exam.totalMarks))}</div>
                <div><strong>Pass Mark:</strong> ${escapeHtml(String(exam.passMark))}</div>
                <div><strong>Start Time:</strong> ${escapeHtml(formatDateTime(exam.startAt))}</div>
                <div><strong>End Time:</strong> ${escapeHtml(formatDateTime(exam.endAt))}</div>
                <div><strong>Duration:</strong> ${exam.durationMinutes ? `${escapeHtml(String(exam.durationMinutes))} min` : "-"}</div>
                <div><strong>Venue:</strong> ${escapeHtml(exam.venue || "-")}</div>
                <div class="full-width"><strong>Instructions:</strong> ${escapeHtml(exam.instructions || "None specified")}</div>
                <div class="full-width"><strong>Created At:</strong> ${escapeHtml(formatDateTime(exam.createdAt))}</div>
            </div>
            <div class="form-actions">
                ${(exam.status === "DRAFT" || exam.status === "SCHEDULED")
                    ? `<button type="button" class="btn btn-success btn-sm" id="exam-detail-publish">✅ Publish Examination</button>`
                    : ""}
                ${exam.status !== "CANCELLED"
                    ? `<button type="button" class="btn btn-danger btn-sm" id="exam-detail-cancel">🚫 Cancel Examination</button>`
                    : ""}
            </div>
        `;
        detailCard.style.display = "block";
        detailCard.scrollIntoView({ behavior: "smooth", block: "nearest" });

        detailBody.querySelector("#exam-detail-publish")?.addEventListener("click", () => handlePublish(exam));
        detailBody.querySelector("#exam-detail-cancel")?.addEventListener("click", () => handleCancel(exam));
    }

    function renderExaminationsTable() {
        const q = (searchInput.value || "").trim().toLowerCase();
        const statusVal = statusFilter.value;
        const unitVal = unitFilter.value;

        const filtered = state.examinations.filter((exam) => {
            if (statusVal && exam.status !== statusVal) return false;
            if (unitVal && exam.academicUnitId !== unitVal) return false;
            if (q) {
                const subject = state.subjectMap.get(exam.subjectId);
                const unit = state.unitMap.get(exam.academicUnitId);
                const haystack = [
                    exam.examinationName,
                    exam.examinationType,
                    exam.examinationMode,
                    exam.venue,
                    subject?.subjectName,
                    subject?.subjectCode,
                    unit?.unitName,
                    unit?.unitCode
                ].filter(Boolean).join(" ").toLowerCase();
                if (!haystack.includes(q)) return false;
            }
            return true;
        });

        countBadge.textContent = `${filtered.length} exam${filtered.length === 1 ? "" : "s"}`;

        if (filtered.length === 0) {
            listContainer.innerHTML = state.examinations.length === 0
                ? `<div class="empty-state">No examinations have been created for your school yet. Use the form above to schedule your first examination.</div>`
                : `<div class="empty-state">No examinations match the selected search or filters.</div>`;
            return;
        }

        listContainer.innerHTML = `
            <div class="table-responsive">
                <table class="data-table">
                    <thead>
                        <tr>
                            <th>Examination</th>
                            <th>Class</th>
                            <th>Subject</th>
                            <th>Type / Mode</th>
                            <th>Schedule</th>
                            <th>Marks (Pass / Max)</th>
                            <th>Status</th>
                            <th>Actions</th>
                        </tr>
                    </thead>
                    <tbody>
                        ${filtered.map((exam) => {
                            const unit = state.unitMap.get(exam.academicUnitId);
                            const subject = state.subjectMap.get(exam.subjectId);
                            const canPublish = exam.status === "DRAFT" || exam.status === "SCHEDULED";
                            const canCancel = exam.status !== "CANCELLED";

                            return `
                                <tr>
                                    <td>
                                        <strong>${escapeHtml(exam.examinationName)}</strong>
                                        ${exam.venue ? `<div style="font-size:0.78rem;color:#5b708b;">📍 ${escapeHtml(exam.venue)}</div>` : ""}
                                    </td>
                                    <td>${escapeHtml(unit ? formatUnitLabel(unit) : "All / Unassigned")}</td>
                                    <td>${escapeHtml(subject ? formatSubjectLabel(subject) : exam.subjectId)}</td>
                                    <td>
                                        <div>${escapeHtml(exam.examinationType)}</div>
                                        <span class="badge badge-info">${escapeHtml(exam.examinationMode)}</span>
                                    </td>
                                    <td>
                                        <div>${escapeHtml(formatDateTime(exam.startAt))}</div>
                                        ${exam.durationMinutes ? `<div style="font-size:0.78rem;color:#5b708b;">⏱ ${escapeHtml(String(exam.durationMinutes))} min</div>` : ""}
                                    </td>
                                    <td><strong>${escapeHtml(String(exam.passMark))} / ${escapeHtml(String(exam.totalMarks))}</strong></td>
                                    <td><span class="badge ${statusBadgeClass(exam.status)}">${escapeHtml(exam.status)}</span></td>
                                    <td>
                                        <div class="exam-actions">
                                            <button type="button" class="btn btn-ghost btn-sm" data-exam-view="${escapeHtml(exam.id)}">View</button>
                                            ${canPublish ? `<button type="button" class="btn btn-success btn-sm" data-exam-publish="${escapeHtml(exam.id)}">Publish</button>` : ""}
                                            ${canCancel ? `<button type="button" class="btn btn-danger btn-sm" data-exam-cancel="${escapeHtml(exam.id)}">Cancel</button>` : ""}
                                        </div>
                                    </td>
                                </tr>
                            `;
                        }).join("")}
                    </tbody>
                </table>
            </div>
        `;

        listContainer.querySelectorAll("[data-exam-view]").forEach((btn) => {
            btn.addEventListener("click", () => {
                const exam = state.examinations.find((e) => e.id === btn.dataset.examView);
                if (exam) renderExamDetail(exam);
            });
        });

        listContainer.querySelectorAll("[data-exam-publish]").forEach((btn) => {
            btn.addEventListener("click", () => {
                const exam = state.examinations.find((e) => e.id === btn.dataset.examPublish);
                if (exam) handlePublish(exam);
            });
        });

        listContainer.querySelectorAll("[data-exam-cancel]").forEach((btn) => {
            btn.addEventListener("click", () => {
                const exam = state.examinations.find((e) => e.id === btn.dataset.examCancel);
                if (exam) handleCancel(exam);
            });
        });
    }

    function handlePublish(exam) {
        showModal({
            type: "info",
            title: "Publish Examination",
            message: `Publish "${exam.examinationName}"? Its status will change to PUBLISHED.`,
            confirmText: "Publish",
            cancelText: "Keep Current",
            onConfirm: async () => {
                try {
                    await apiRequest(`/examinations/${exam.id}/publish`, { method: "POST" });
                    showToast(`Examination "${exam.examinationName}" published!`, "success");
                    showBanner("success", `Examination "${exam.examinationName}" is now PUBLISHED.`);
                    await loadExaminations();
                } catch (err) {
                    showBanner("error", `Failed to publish examination: ${err.message}`);
                    showToast(err.message, "error");
                }
            }
        });
    }

    function handleCancel(exam) {
        showModal({
            type: "danger",
            title: "Cancel Examination",
            message: `Are you sure you want to cancel "${exam.examinationName}"? Its status will be marked CANCELLED.`,
            confirmText: "Cancel Examination",
            cancelText: "Keep Active",
            onConfirm: async () => {
                try {
                    await apiRequest(`/examinations/${exam.id}/cancel`, { method: "POST" });
                    showToast(`Examination "${exam.examinationName}" cancelled.`, "info");
                    showBanner("warning", `Examination "${exam.examinationName}" has been CANCELLED.`);
                    await loadExaminations();
                } catch (err) {
                    showBanner("error", `Failed to cancel examination: ${err.message}`);
                    showToast(err.message, "error");
                }
            }
        });
    }

    async function handleCreateSubmit(event) {
        event.preventDefault();
        if (state.isSubmitting) return;

        const academicYearId = yearSelect.value;
        const academicPeriodId = periodSelect.value;
        const subjectId = subjectSelect.value;
        const academicUnitId = unitSelect.value || null;
        const examinationName = (nameInput.value || "").trim();
        const examinationType = typeSelect.value;
        const examinationMode = modeSelect.value;
        const totalMarks = Number(totalMarksInput.value);
        const passMark = Number(passMarkInput.value);
        const examDate = dateInput.value;
        const startTime = startTimeInput.value;
        const endTime = endTimeInput.value;
        const durationRaw = durationInput.value ? Number(durationInput.value) : null;
        const venue = (venueInput.value || "").trim() || null;
        const instructions = (instructionsInput.value || "").trim() || null;

        if (!academicYearId) {
            showBanner("error", "Please select an Academic Year.");
            yearSelect.focus();
            return;
        }
        if (!academicPeriodId) {
            showBanner("error", "Please select an Academic Period / Term. (Create one under Academic Structure if none exist.)");
            periodSelect.focus();
            return;
        }
        if (!subjectId) {
            showBanner("error", "Please select a Subject. (Create one under Subject Management if none exist.)");
            subjectSelect.focus();
            return;
        }
        if (!examinationName) {
            showBanner("error", "Examination Name is required.");
            nameInput.focus();
            return;
        }
        if (!Number.isFinite(totalMarks) || totalMarks < 1) {
            showBanner("error", "Maximum Marks must be at least 1.");
            totalMarksInput.focus();
            return;
        }
        if (!Number.isFinite(passMark) || passMark < 0) {
            showBanner("error", "Pass Mark cannot be negative.");
            passMarkInput.focus();
            return;
        }
        if (passMark > totalMarks) {
            showBanner("error", "Pass Mark cannot exceed Maximum Marks.");
            passMarkInput.focus();
            return;
        }

        let startAt = null;
        let endAt = null;
        if (examDate && startTime) {
            const startDt = new Date(`${examDate}T${startTime}:00`);
            if (Number.isNaN(startDt.getTime())) {
                showBanner("error", "Invalid Examination Date or Start Time.");
                return;
            }
            startAt = startDt.toISOString();

            if (endTime) {
                const endDt = new Date(`${examDate}T${endTime}:00`);
                if (Number.isNaN(endDt.getTime()) || endDt <= startDt) {
                    showBanner("error", "Examination End Time must be after Start Time.");
                    endTimeInput.focus();
                    return;
                }
                endAt = endDt.toISOString();
            }
        }

        const payload = {
            academicYearId,
            academicPeriodId,
            subjectId,
            academicUnitId,
            examinationName,
            examinationType,
            examinationMode,
            totalMarks,
            passMark,
            startAt,
            endAt,
            durationMinutes: durationRaw && durationRaw >= 1 ? Math.round(durationRaw) : null,
            venue,
            instructions
        };

        state.isSubmitting = true;
        submitBtn.disabled = true;
        submitBtn.textContent = "⏳ Creating Examination...";
        showBanner("info", "Saving examination to PostgreSQL...");

        try {
            const res = await apiRequest("/examinations", {
                method: "POST",
                body: JSON.stringify(payload)
            });
            const created = res.data;
            showBanner("success", `Examination "${created.examinationName}" created (${created.status}).`);
            showToast("Examination created successfully!", "success");
            nameInput.value = "";
            venueInput.value = "";
            instructionsInput.value = "";
            await loadExaminations();
            renderExamDetail(created);
        } catch (err) {
            const detail = err.fieldErrors?.length
                ? ` (${err.fieldErrors.map((f) => `${f.field}: ${f.message}`).join(", ")})`
                : "";
            showBanner("error", `Failed to create examination: ${err.message}${detail}`);
            showToast(err.message, "error");
        } finally {
            state.isSubmitting = false;
            submitBtn.disabled = false;
            submitBtn.textContent = "💾 Create Examination";
        }
    }

    async function bootstrapData() {
        state.isLoading = true;
        showBanner("", "");

        try {
            const [yearsRes, unitsRes, subjectsRes, allPeriodsRes] = await Promise.all([
                apiRequest("/academic-years"),
                apiRequest("/academic-units"),
                apiRequest("/subjects"),
                apiRequest("/academic-periods")
            ]);

            state.years = yearsRes.data || [];
            state.yearMap.clear();
            state.years.forEach((y) => state.yearMap.set(y.id, y));

            state.units = unitsRes.data || [];
            state.unitMap.clear();
            state.units.forEach((u) => state.unitMap.set(u.id, u));

            state.subjects = subjectsRes.data || [];
            state.subjectMap.clear();
            state.subjects.forEach((s) => state.subjectMap.set(s.id, s));

            const allPeriods = allPeriodsRes.data || [];
            state.periodMap.clear();
            state.periodsByYear.clear();
            allPeriods.forEach((p) => {
                state.periodMap.set(p.id, p);
                const bucket = state.periodsByYear.get(p.academicYearId) || [];
                bucket.push(p);
                state.periodsByYear.set(p.academicYearId, bucket);
            });

            if (state.years.length === 0) {
                yearSelect.innerHTML = `<option value="">No academic years configured yet</option>`;
                periodSelect.innerHTML = `<option value="">No academic periods configured yet</option>`;
            } else {
                const activeYear = state.years.find((y) => y.status === "ACTIVE") || state.years[0];
                yearSelect.innerHTML = state.years.map((y) => `
                    <option value="${escapeHtml(y.id)}" ${y.id === activeYear.id ? "selected" : ""}>
                        ${escapeHtml(y.yearName)} (${escapeHtml(y.status)})
                    </option>
                `).join("");
                await loadPeriodsForYear(activeYear.id);
            }

            unitSelect.innerHTML = `<option value="">All Classes / Unassigned</option>` + state.units.map((u) => `
                <option value="${escapeHtml(u.id)}">${escapeHtml(formatUnitLabel(u))}</option>
            `).join("");
            if (state.units.length > 0) {
                unitSelect.value = state.units[0].id;
            }

            unitFilter.innerHTML = `<option value="">All Classes</option>` + state.units.map((u) => `
                <option value="${escapeHtml(u.id)}">${escapeHtml(formatUnitLabel(u))}</option>
            `).join("");

            if (state.subjects.length === 0) {
                subjectSelect.innerHTML = `<option value="">No subjects configured yet (add under Subjects)</option>`;
            } else {
                subjectSelect.innerHTML = state.subjects.map((s, idx) => `
                    <option value="${escapeHtml(s.id)}" ${idx === 0 ? "selected" : ""}>
                        ${escapeHtml(formatSubjectLabel(s))}
                    </option>
                `).join("");
            }

            if (state.years.length === 0 || state.subjects.length === 0) {
                const missing = [];
                if (state.years.length === 0) missing.push("Academic Year & Period");
                if (state.subjects.length === 0) missing.push("at least one Subject");
                showBanner("warning", `Setup needed before creating an examination: please configure ${missing.join(" and ")} first.`);
            }

            await loadExaminations();
        } catch (err) {
            showBanner("error", `Failed to initialize Examinations module: ${err.message}`);
            listContainer.innerHTML = `<div class="empty-state">Unable to load examinations from server.</div>`;
        } finally {
            state.isLoading = false;
        }
    }

    yearSelect.addEventListener("change", () => loadPeriodsForYear(yearSelect.value));
    dateInput.addEventListener("change", syncDurationFromTimes);
    startTimeInput.addEventListener("change", syncDurationFromTimes);
    endTimeInput.addEventListener("change", syncDurationFromTimes);
    createForm.addEventListener("submit", handleCreateSubmit);
    createForm.addEventListener("reset", () => {
        showBanner("", "");
        setTimeout(() => {
            dateInput.value = todayIsoDate();
            startTimeInput.value = "09:00";
            endTimeInput.value = "11:00";
            durationInput.value = "120";
            totalMarksInput.value = "100";
            passMarkInput.value = "50";
        }, 0);
    });
    refreshBtn.addEventListener("click", () => bootstrapData());
    searchInput.addEventListener("input", () => renderExaminationsTable());
    statusFilter.addEventListener("change", () => renderExaminationsTable());
    unitFilter.addEventListener("change", () => renderExaminationsTable());
    closeDetailBtn.addEventListener("click", () => {
        detailCard.style.display = "none";
        state.selectedExamId = null;
    });

    bootstrapData();
}
