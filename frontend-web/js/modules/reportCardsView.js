import { apiRequest } from "../core/apiClient.js";
import { authStore } from "../core/authStore.js";
import { escapeHtml } from "../components/modal.js";
import { showToast } from "../components/toast.js";

function formatUnitLabel(unit) {
    if (!unit) return "Unknown Class";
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
 * Interactive School Admin Report Cards & PDF Download Module.
 * Uses ONLY verified existing Spring Boot REST endpoints under /api/v1:
 *  - GET /api/v1/academic-years
 *  - GET /api/v1/academic-periods?academicYearId={id}
 *  - GET /api/v1/academic-units
 *  - GET /api/v1/subjects
 *  - GET /api/v1/students?status=ACTIVE&size=100
 *  - GET /api/v1/students/{id}/enrollments
 *  - GET /api/v1/results?academicPeriodId={id}
 *  - GET /api/v1/reports/students/{studentId}/pdf?enrollmentId={id}&academicPeriodId={id}
 */
export async function renderReportCardsView() {
    const user = authStore.getUser();
    const schoolName = user?.institution?.name || "Your School";

    if (authStore.isDemoMode() || !authStore.getAccessToken()) {
        return {
            html: `
                <section class="hero-banner">
                    <div>
                        <h2>Report Cards — ${escapeHtml(schoolName)}</h2>
                        <p>Review calculated student results and download official PDF report cards.</p>
                    </div>
                </section>
                <div class="glass-card">
                    <div class="card-header"><h3>Live Backend Login Required</h3></div>
                    <div class="card-body">
                        <div class="report-alert warning" role="alert">
                            Sign in with a live School Admin account connected to the Spring Boot backend to view calculated results and download official PDF report cards for your school.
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
                    <h2>Student Report Cards</h2>
                    <p>Inspect calculated results and download official PDF report cards for ${escapeHtml(schoolName)} (strictly isolated to your institution).</p>
                </div>
                <button type="button" class="btn btn-ghost" id="rc-refresh-btn">🔄 Refresh All</button>
            </section>

            <section class="kpi-grid" aria-live="polite">
                <div class="kpi-card blue"><div class="kpi-icon">🎓</div><div><div class="kpi-value" id="rc-kpi-eligible">0</div><div class="kpi-label">Eligible Students (Class)</div></div></div>
                <div class="kpi-card purple"><div class="kpi-icon">📚</div><div><div class="kpi-value" id="rc-kpi-subjects">0</div><div class="kpi-label">Subjects Graded</div></div></div>
                <div class="kpi-card green"><div class="kpi-icon">📈</div><div><div class="kpi-value" id="rc-kpi-average">0.0%</div><div class="kpi-label">Student Average</div></div></div>
                <div class="kpi-card red"><div class="kpi-icon">✅</div><div><div class="kpi-value" id="rc-kpi-published">0</div><div class="kpi-label">Published Subjects</div></div></div>
            </section>

            <div class="glass-card">
                <div class="card-header">
                    <h3>🎯 Select Academic Year, Period, Class &amp; Student</h3>
                    <span class="badge badge-info" id="rc-status-badge">Loading...</span>
                </div>
                <div class="card-body">
                    <div id="rc-banner-area"></div>

                    <div class="report-selector-grid">
                        <div class="form-group">
                            <label class="form-label" for="rc-year">Academic Year <span class="req">*</span></label>
                            <select class="form-control" id="rc-year" required>
                                <option value="">Loading academic years...</option>
                            </select>
                        </div>

                        <div class="form-group">
                            <label class="form-label" for="rc-period">Academic Period / Term <span class="req">*</span></label>
                            <select class="form-control" id="rc-period" required>
                                <option value="">Select academic year first...</option>
                            </select>
                        </div>

                        <div class="form-group">
                            <label class="form-label" for="rc-unit">Class / Academic Unit <span class="req">*</span></label>
                            <select class="form-control" id="rc-unit" required>
                                <option value="">Loading classes...</option>
                            </select>
                        </div>

                        <div class="form-group">
                            <label class="form-label" for="rc-student">Student <span class="req">*</span></label>
                            <select class="form-control" id="rc-student" required>
                                <option value="">Select class first...</option>
                            </select>
                        </div>
                    </div>

                    <div id="rc-student-meta" class="report-meta-strip"></div>

                    <div class="report-actions">
                        <button type="button" class="btn btn-primary" id="rc-download-selected-btn" disabled>📄 Download PDF Report Card</button>
                        <button type="button" class="btn btn-ghost" id="rc-open-selected-btn" disabled>👁️ Open PDF in New Tab</button>
                    </div>
                </div>
            </div>

            <div class="glass-card">
                <div class="card-header">
                    <h3 id="rc-results-title">📊 Selected Student Calculated Results</h3>
                    <span class="badge badge-info" id="rc-results-badge">0 subjects</span>
                </div>
                <div class="card-body" id="rc-results-container">
                    <div class="empty-state">Select an Academic Year, Period, Class, and Student to view calculated results.</div>
                </div>
            </div>

            <div class="glass-card">
                <div class="card-header">
                    <h3>📋 Class Students &amp; PDF Report Card Downloads</h3>
                    <span class="badge badge-info" id="rc-class-count-badge">0 students</span>
                </div>
                <div class="card-body" id="rc-class-roster-container">
                    <div class="empty-state">Loading class roster...</div>
                </div>
            </div>
        `,
        bind: (root) => {
            initReportCardsController(root);
        }
    };
}

function initReportCardsController(root) {
    const yearSelect = root.querySelector("#rc-year");
    const periodSelect = root.querySelector("#rc-period");
    const unitSelect = root.querySelector("#rc-unit");
    const studentSelect = root.querySelector("#rc-student");

    const bannerArea = root.querySelector("#rc-banner-area");
    const statusBadge = root.querySelector("#rc-status-badge");
    const studentMeta = root.querySelector("#rc-student-meta");
    const downloadSelectedBtn = root.querySelector("#rc-download-selected-btn");
    const openSelectedBtn = root.querySelector("#rc-open-selected-btn");
    const refreshBtn = root.querySelector("#rc-refresh-btn");

    const resultsTitle = root.querySelector("#rc-results-title");
    const resultsBadge = root.querySelector("#rc-results-badge");
    const resultsContainer = root.querySelector("#rc-results-container");
    const classCountBadge = root.querySelector("#rc-class-count-badge");
    const classRosterContainer = root.querySelector("#rc-class-roster-container");

    const kpiEligible = root.querySelector("#rc-kpi-eligible");
    const kpiSubjects = root.querySelector("#rc-kpi-subjects");
    const kpiAverage = root.querySelector("#rc-kpi-average");
    const kpiPublished = root.querySelector("#rc-kpi-published");

    const state = {
        years: [],
        yearMap: new Map(),
        periodsByYear: new Map(),
        periodMap: new Map(),
        units: [],
        unitMap: new Map(),
        subjectMap: new Map(),
        allActiveStudents: [],
        enrollmentsByStudent: new Map(),
        periodResults: [],
        classRoster: [], // [{ student, enrollment, results, average, publishedCount }]
        isBusy: false
    };

    function showBanner(type, message) {
        if (!message) {
            bannerArea.innerHTML = "";
            return;
        }
        const role = type === "error" || type === "warning" ? "alert" : "status";
        bannerArea.innerHTML = `<div class="report-alert ${type}" role="${role}">${escapeHtml(message)}</div>`;
    }

    function getSelectedEntry() {
        const studentId = studentSelect.value;
        return state.classRoster.find((r) => r.student.id === studentId) || null;
    }

    function computeAverage(results) {
        if (!results || results.length === 0) return null;
        const sum = results.reduce((acc, r) => acc + Number(r.totalScore || 0), 0);
        return sum / results.length;
    }

    async function loadStudentsAndEnrollments() {
        const res = await apiRequest("/students?status=ACTIVE&size=100");
        const students = res.data?.items || [];
        state.allActiveStudents = students;
        state.enrollmentsByStudent.clear();

        if (students.length > 0) {
            await Promise.all(
                students.map(async (student) => {
                    try {
                        const enRes = await apiRequest(`/students/${student.id}/enrollments`);
                        state.enrollmentsByStudent.set(student.id, enRes.data || []);
                    } catch {
                        state.enrollmentsByStudent.set(student.id, []);
                    }
                })
            );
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
                periodSelect.innerHTML = `<option value="">No academic periods configured</option>`;
            } else {
                const active = periods.find((p) => p.status === "ACTIVE") || periods[0];
                periodSelect.innerHTML = periods.map((p) => `
                    <option value="${escapeHtml(p.id)}" ${p.id === active.id ? "selected" : ""}>
                        ${escapeHtml(p.periodName)} (${escapeHtml(p.status)})
                    </option>
                `).join("");
            }
        } catch (err) {
            periodSelect.innerHTML = `<option value="">Failed to load periods</option>`;
            showBanner("error", `Failed to load academic periods: ${err.message}`);
        }
    }

    async function loadPeriodResults(periodId) {
        if (!periodId) {
            state.periodResults = [];
            return;
        }
        const res = await apiRequest(`/results?academicPeriodId=${encodeURIComponent(periodId)}`);
        state.periodResults = res.data || [];
    }

    async function refreshSelectionView() {
        const yearId = yearSelect.value;
        const periodId = periodSelect.value;
        const unitId = unitSelect.value;

        if (!yearId || !periodId || !unitId) {
            state.classRoster = [];
            studentSelect.innerHTML = `<option value="">Select year, period, and class first...</option>`;
            studentMeta.innerHTML = "";
            resultsContainer.innerHTML = `<div class="empty-state">Select an Academic Year, Academic Period, and Class to load students and results.</div>`;
            classRosterContainer.innerHTML = `<div class="empty-state">Select filters above to view eligible students.</div>`;
            updateActionButtonsAndKpis();
            return;
        }

        statusBadge.textContent = "Loading results...";
        resultsContainer.innerHTML = `<div class="empty-state">Loading calculated results from server...</div>`;
        classRosterContainer.innerHTML = `<div class="empty-state">Loading enrolled students...</div>`;

        try {
            await loadPeriodResults(periodId);

            const resultsByEnrollment = new Map();
            for (const r of state.periodResults) {
                const bucket = resultsByEnrollment.get(r.enrollmentId) || [];
                bucket.push(r);
                resultsByEnrollment.set(r.enrollmentId, bucket);
            }

            const roster = [];
            for (const student of state.allActiveStudents) {
                const enrolls = state.enrollmentsByStudent.get(student.id) || [];
                const match = enrolls.find((en) => {
                    const active = !en.enrollmentStatus || en.enrollmentStatus === "ACTIVE";
                    return active && en.academicYearId === yearId && en.academicUnitId === unitId;
                });
                if (match) {
                    const studentResults = resultsByEnrollment.get(match.id) || [];
                    roster.push({
                        student,
                        enrollment: match,
                        results: studentResults,
                        average: computeAverage(studentResults),
                        publishedCount: studentResults.filter((r) => r.status === "PUBLISHED").length
                    });
                }
            }

            state.classRoster = roster;

            const prevStudentId = studentSelect.value;
            if (roster.length === 0) {
                studentSelect.innerHTML = `<option value="">No enrolled students in this class</option>`;
            } else {
                const preferred = roster.find((r) => r.student.id === prevStudentId)
                    || roster.find((r) => r.results.length > 0)
                    || roster[0];
                studentSelect.innerHTML = roster.map((entry) => `
                    <option value="${escapeHtml(entry.student.id)}" ${entry.student.id === preferred.student.id ? "selected" : ""}>
                        ${escapeHtml(entry.student.admissionNumber)} — ${escapeHtml(entry.student.firstName)} ${escapeHtml(entry.student.lastName)} (${entry.results.length} subject${entry.results.length === 1 ? "" : "s"})
                    </option>
                `).join("");
            }

            statusBadge.textContent = `${roster.length} student${roster.length === 1 ? "" : "s"} loaded`;
            renderClassRosterTable();
            renderSelectedStudentView();
        } catch (err) {
            statusBadge.textContent = "Error";
            showBanner("error", `Failed to load report card data: ${err.message}`);
            resultsContainer.innerHTML = `<div class="report-alert error" role="alert">Unable to load results: ${escapeHtml(err.message)}</div>`;
        }
    }

    function updateActionButtonsAndKpis() {
        const entry = getSelectedEntry();
        const eligibleCount = state.classRoster.filter((r) => r.results.length > 0).length;
        const subjectsCount = entry ? entry.results.length : 0;
        const avgStr = entry && entry.average !== null ? `${entry.average.toFixed(1)}%` : "0.0%";
        const pubCount = entry ? entry.publishedCount : 0;

        kpiEligible.textContent = String(eligibleCount);
        kpiSubjects.textContent = String(subjectsCount);
        kpiAverage.textContent = avgStr;
        kpiPublished.textContent = String(pubCount);

        const canDownload = !state.isBusy && Boolean(entry) && Boolean(periodSelect.value) && entry.results.length > 0;
        downloadSelectedBtn.disabled = !canDownload;
        openSelectedBtn.disabled = !canDownload;
    }

    function renderSelectedStudentView() {
        const entry = getSelectedEntry();
        const year = state.yearMap.get(yearSelect.value);
        const period = state.periodMap.get(periodSelect.value);
        const unit = state.unitMap.get(unitSelect.value);

        if (!entry) {
            studentMeta.innerHTML = "";
            resultsTitle.textContent = "📊 Selected Student Calculated Results";
            resultsBadge.textContent = "0 subjects";
            resultsContainer.innerHTML = `<div class="empty-state">No student selected or no students enrolled in this class yet.</div>`;
            updateActionButtonsAndKpis();
            return;
        }

        const { student, enrollment, results, average } = entry;
        const avgDisplay = average !== null ? `${average.toFixed(1)}%` : "No results yet";
        const overallPassBadge = average === null
            ? `<span class="badge badge-info">Pending Grading</span>`
            : average >= 50
                ? `<span class="badge badge-success">Passed</span>`
                : `<span class="badge badge-danger">Needs Improvement</span>`;

        studentMeta.innerHTML = `
            <div><strong>Student:</strong> ${escapeHtml(student.firstName)} ${escapeHtml(student.lastName)} (${escapeHtml(student.admissionNumber)})</div>
            <div><strong>Class:</strong> ${escapeHtml(formatUnitLabel(unit))}</div>
            <div><strong>Academic Year / Period:</strong> ${escapeHtml(year ? year.yearName : "-")} / ${escapeHtml(period ? period.periodName : "-")}</div>
            <div><strong>Roll No.:</strong> ${escapeHtml(enrollment.rollNumber || "-")}</div>
            <div><strong>Average:</strong> <strong>${escapeHtml(avgDisplay)}</strong> ${overallPassBadge}</div>
        `;

        resultsTitle.textContent = `📊 Calculated Results — ${student.firstName} ${student.lastName} (${student.admissionNumber})`;
        resultsBadge.textContent = `${results.length} subject${results.length === 1 ? "" : "s"}`;

        if (results.length === 0) {
            resultsContainer.innerHTML = `
                <div class="empty-state">
                    No calculated results exist yet for <strong>${escapeHtml(student.firstName)} ${escapeHtml(student.lastName)}</strong> in this academic period. Enter and calculate marks under <strong>Marks &amp; Grading</strong> first to generate their PDF report card.
                </div>
            `;
            updateActionButtonsAndKpis();
            return;
        }

        resultsContainer.innerHTML = `
            <div class="table-responsive">
                <table class="data-table">
                    <thead>
                        <tr>
                            <th>Subject</th>
                            <th>Total Score</th>
                            <th>Grade</th>
                            <th>Grade Points</th>
                            <th>Pass / Fail</th>
                            <th>Remarks</th>
                            <th>Version</th>
                            <th>Publish Status</th>
                            <th>Calculated At</th>
                        </tr>
                    </thead>
                    <tbody>
                        ${results.map((r) => {
                            const subject = state.subjectMap.get(r.subjectId);
                            const score = Number(r.totalScore || 0);
                            const passed = score >= 50;
                            const passBadge = passed
                                ? `<span class="badge badge-success">PASS</span>`
                                : `<span class="badge badge-danger">FAIL</span>`;
                            const pubBadge = r.status === "PUBLISHED"
                                ? `<span class="badge badge-success">PUBLISHED</span>`
                                : `<span class="badge badge-warning">${escapeHtml(r.status)}</span>`;

                            return `
                                <tr>
                                    <td><strong>${escapeHtml(subject ? formatSubjectLabel(subject) : r.subjectId)}</strong></td>
                                    <td><strong>${escapeHtml(String(r.totalScore))}%</strong></td>
                                    <td><span class="badge badge-info">${escapeHtml(r.gradeLabel || "-")}</span></td>
                                    <td>${r.gradePoints != null ? escapeHtml(String(r.gradePoints)) : "-"}</td>
                                    <td>${passBadge}</td>
                                    <td>${escapeHtml(r.remarks || "-")}</td>
                                    <td>v${escapeHtml(String(r.calculationVersion))}</td>
                                    <td>${pubBadge}</td>
                                    <td>${escapeHtml(formatDateTime(r.calculatedAt))}</td>
                                </tr>
                            `;
                        }).join("")}
                    </tbody>
                </table>
            </div>
        `;

        updateActionButtonsAndKpis();
    }

    function renderClassRosterTable() {
        classCountBadge.textContent = `${state.classRoster.length} student${state.classRoster.length === 1 ? "" : "s"}`;

        if (state.classRoster.length === 0) {
            classRosterContainer.innerHTML = `<div class="empty-state">No students are enrolled in this class for the selected academic year.</div>`;
            return;
        }

        classRosterContainer.innerHTML = `
            <div class="table-responsive">
                <table class="data-table">
                    <thead>
                        <tr>
                            <th>Admission No.</th>
                            <th>Student Name</th>
                            <th>Roll No.</th>
                            <th>Subjects Graded</th>
                            <th>Average Score</th>
                            <th>Published</th>
                            <th>Report Card Action</th>
                        </tr>
                    </thead>
                    <tbody>
                        ${state.classRoster.map((entry) => {
                            const eligible = entry.results.length > 0;
                            const avgText = entry.average !== null ? `${entry.average.toFixed(1)}%` : "-";
                            return `
                                <tr>
                                    <td><strong>${escapeHtml(entry.student.admissionNumber)}</strong></td>
                                    <td>${escapeHtml(entry.student.firstName)} ${escapeHtml(entry.student.lastName)}</td>
                                    <td>${escapeHtml(entry.enrollment.rollNumber || "-")}</td>
                                    <td>${entry.results.length}</td>
                                    <td><strong>${escapeHtml(avgText)}</strong></td>
                                    <td>${entry.publishedCount} / ${entry.results.length}</td>
                                    <td>
                                        <div class="report-row-actions">
                                            <button type="button" class="btn btn-ghost btn-sm" data-select-student="${escapeHtml(entry.student.id)}">View Results</button>
                                            ${eligible
                                                ? `<button type="button" class="btn btn-primary btn-sm" data-download-pdf="${escapeHtml(entry.student.id)}">📄 Download PDF Report Card</button>`
                                                : `<span class="badge badge-warning">No Calculated Results</span>`}
                                        </div>
                                    </td>
                                </tr>
                            `;
                        }).join("")}
                    </tbody>
                </table>
            </div>
        `;

        classRosterContainer.querySelectorAll("[data-select-student]").forEach((btn) => {
            btn.addEventListener("click", () => {
                studentSelect.value = btn.dataset.selectStudent;
                renderSelectedStudentView();
                resultsContainer.scrollIntoView({ behavior: "smooth", block: "nearest" });
            });
        });

        classRosterContainer.querySelectorAll("[data-download-pdf]").forEach((btn) => {
            btn.addEventListener("click", () => {
                const entry = state.classRoster.find((r) => r.student.id === btn.dataset.downloadPdf);
                if (entry) {
                    downloadStudentPdf(entry, false, btn);
                }
            });
        });
    }

    async function downloadStudentPdf(entry, openInNewTab, triggerButton) {
        const periodId = periodSelect.value;
        if (!entry || !periodId) {
            showBanner("error", "Please select an Academic Period and an eligible Student before downloading the report card.");
            return;
        }
        if (entry.results.length === 0) {
            showBanner("warning", "This student has no calculated results for the selected academic period yet.");
            return;
        }

        const originalText = triggerButton ? triggerButton.textContent : "";
        state.isBusy = true;
        updateActionButtonsAndKpis();
        if (triggerButton) {
            triggerButton.disabled = true;
            triggerButton.textContent = "⏳ Generating PDF...";
        }
        showBanner("info", `Generating PDF report card for ${entry.student.firstName} ${entry.student.lastName}...`);

        try {
            const path = `/reports/students/${encodeURIComponent(entry.student.id)}/pdf?enrollmentId=${encodeURIComponent(entry.enrollment.id)}&academicPeriodId=${encodeURIComponent(periodId)}`;
            const blob = await apiRequest(path);

            if (!(blob instanceof Blob) || blob.size === 0) {
                throw new Error("Server returned an empty PDF response.");
            }

            const pdfUrl = URL.createObjectURL(blob);
            if (openInNewTab) {
                window.open(pdfUrl, "_blank", "noopener");
            } else {
                const link = document.createElement("a");
                link.href = pdfUrl;
                link.download = `report-card-${entry.student.admissionNumber || entry.student.id}.pdf`;
                document.body.appendChild(link);
                link.click();
                link.remove();
            }
            setTimeout(() => URL.revokeObjectURL(pdfUrl), 60000);

            showBanner("success", `PDF report card generated for ${entry.student.firstName} ${entry.student.lastName} (${entry.student.admissionNumber}).`);
            showToast("PDF report card ready!", "success");
        } catch (err) {
            showBanner("error", `Failed to download PDF report card: ${err.message}`);
            showToast(err.message, "error");
        } finally {
            state.isBusy = false;
            if (triggerButton) {
                triggerButton.textContent = originalText;
                triggerButton.disabled = false;
            }
            updateActionButtonsAndKpis();
        }
    }

    async function bootstrapData() {
        state.isBusy = true;
        updateActionButtonsAndKpis();
        showBanner("", "");

        try {
            const [yearsRes, unitsRes, subjectsRes] = await Promise.all([
                apiRequest("/academic-years"),
                apiRequest("/academic-units"),
                apiRequest("/subjects"),
                loadStudentsAndEnrollments()
            ]);

            state.years = yearsRes.data || [];
            state.yearMap.clear();
            state.years.forEach((y) => state.yearMap.set(y.id, y));

            state.units = unitsRes.data || [];
            state.unitMap.clear();
            state.units.forEach((u) => state.unitMap.set(u.id, u));

            state.subjectMap.clear();
            (subjectsRes.data || []).forEach((s) => state.subjectMap.set(s.id, s));

            if (state.years.length === 0) {
                yearSelect.innerHTML = `<option value="">No academic years configured</option>`;
                periodSelect.innerHTML = `<option value="">No academic periods configured</option>`;
            } else {
                const activeYear = state.years.find((y) => y.status === "ACTIVE") || state.years[0];
                yearSelect.innerHTML = state.years.map((y) => `
                    <option value="${escapeHtml(y.id)}" ${y.id === activeYear.id ? "selected" : ""}>
                        ${escapeHtml(y.yearName)} (${escapeHtml(y.status)})
                    </option>
                `).join("");
                await loadPeriodsForYear(activeYear.id);
            }

            if (state.units.length === 0) {
                unitSelect.innerHTML = `<option value="">No classes configured</option>`;
            } else {
                unitSelect.innerHTML = state.units.map((u, idx) => `
                    <option value="${escapeHtml(u.id)}" ${idx === 0 ? "selected" : ""}>
                        ${escapeHtml(formatUnitLabel(u))}
                    </option>
                `).join("");
            }

            await refreshSelectionView();
        } catch (err) {
            statusBadge.textContent = "Load Failed";
            showBanner("error", `Failed to initialize Report Cards view: ${err.message}`);
            resultsContainer.innerHTML = `<div class="empty-state">Unable to load report cards data.</div>`;
        } finally {
            state.isBusy = false;
            updateActionButtonsAndKpis();
        }
    }

    yearSelect.addEventListener("change", async () => {
        await loadPeriodsForYear(yearSelect.value);
        await refreshSelectionView();
    });
    periodSelect.addEventListener("change", () => refreshSelectionView());
    unitSelect.addEventListener("change", () => refreshSelectionView());
    studentSelect.addEventListener("change", () => renderSelectedStudentView());
    downloadSelectedBtn.addEventListener("click", () => downloadStudentPdf(getSelectedEntry(), false, downloadSelectedBtn));
    openSelectedBtn.addEventListener("click", () => downloadStudentPdf(getSelectedEntry(), true, openSelectedBtn));
    refreshBtn.addEventListener("click", () => bootstrapData());

    bootstrapData();
}
