import { apiRequest } from "../core/apiClient.js";
import { authStore } from "../core/authStore.js";
import { APP_CONFIG } from "../core/config.js";
import { escapeHtml, showModal } from "../components/modal.js";
import { showToast } from "../components/toast.js";
<<<<<<< HEAD
import { renderResultsReportCardsView } from "./marksGradingView.js";
import { renderAttendanceView } from "./attendanceView.js";
=======
import { renderExamsView } from "./examinationsView.js";
>>>>>>> feature/school-admin-examinations-ui

/**
 * School Admin Portal Views matching the approved T & T Junior School mockups.
 * Strictly tenant-isolated: displays ONLY this school's name, motto, and records.
 */
export async function renderSchoolAdminRoute(route, onNavigate) {
    switch (route) {
        case "sc-students": return renderStudentsView();
        case "sc-teachers": return renderTeachersView();
        case "sc-classes": return renderClassesView();
        case "sc-subjects": return renderSubjectsView();
        case "sc-attendance": return renderAttendanceView();
        case "sc-exams": return renderExamsView();
        case "sc-marks": return renderResultsReportCardsView();
        case "sc-finance": return renderFinanceView();
        case "sc-library": return renderLibraryView();
        case "sc-notifications": return renderNotificationsView();
        case "sc-settings": return renderSchoolSettingsView();
        case "sc-support": return renderSchoolSupportView();
        default: return renderSchoolDashboard(onNavigate);
    }
}

async function renderSchoolDashboard(onNavigate) {
    const school = authStore.getUser()?.institution || { name: "Registered School", motto: "Learn • Grow • Excel", district: "Kampala", countryCode: "UG" };
    let data = {
        school,
        totalStudents: 1245,
        activeStudents: 1220,
        totalTeachers: 86,
        activeTeachers: 86,
        totalClasses: 32,
        totalSubjects: 24,
        recentStudents: [
            { admissionNumber: "STU-2026-001", firstName: "Grace", lastName: "Nankinga", status: "ACTIVE" },
            { admissionNumber: "STU-2026-002", firstName: "Daniel", lastName: "Kato", status: "ACTIVE" }
        ]
    };

    if (!authStore.isDemoMode()) {
        try { data = (await apiRequest("/school/dashboard")).data; } catch (err) { showToast(err.message, "error"); }
    }

    return {
        html: `
            <section class="hero-banner">
                <div>
                    <h2>Welcome to ${escapeHtml(data.school?.name || school.name)}!</h2>
                    <p class="hero-motto">"${escapeHtml(data.school?.motto || "Together for Academic Excellence")}"</p>
                </div>
                <button type="button" class="btn btn-primary" data-jump="sc-students">🎓 Manage Students</button>
            </section>

            <section class="kpi-grid">
                <div class="kpi-card blue"><div class="kpi-icon">🎓</div><div><div class="kpi-value">${data.totalStudents}</div><div class="kpi-label">Total Students</div></div></div>
                <div class="kpi-card red"><div class="kpi-icon">👨‍🏫</div><div><div class="kpi-value">${data.totalTeachers}</div><div class="kpi-label">Total Teachers</div></div></div>
                <div class="kpi-card green"><div class="kpi-icon">🏛️</div><div><div class="kpi-value">${data.totalClasses}</div><div class="kpi-label">Active Classes</div></div></div>
                <div class="kpi-card purple"><div class="kpi-icon">📚</div><div><div class="kpi-value">${data.totalSubjects}</div><div class="kpi-label">Active Subjects</div></div></div>
            </section>

            <section class="grid-2-1">
                <div class="glass-card">
                    <div class="card-header"><h3>⭐ Quick Actions</h3></div>
                    <div class="card-body">
                        <div class="quick-actions-grid">
                            <button type="button" class="quick-tile" data-jump="sc-students"><span class="qt-icon">🎓</span><span>Add Student</span></button>
                            <button type="button" class="quick-tile" data-jump="sc-teachers"><span class="qt-icon">👨‍🏫</span><span>Add Teacher</span></button>
                            <button type="button" class="quick-tile" data-jump="sc-attendance"><span class="qt-icon">✅</span><span>Record Attendance</span></button>
                            <button type="button" class="quick-tile" data-jump="sc-marks"><span class="qt-icon">📝</span><span>Enter Marks</span></button>
                            <button type="button" class="quick-tile" data-jump="sc-finance"><span class="qt-icon">💰</span><span>Manage Fees</span></button>
                            <button type="button" class="quick-tile" data-jump="sc-library"><span class="qt-icon">📖</span><span>Library</span></button>
                        </div>
                    </div>
                </div>

                <div class="glass-card">
                    <div class="card-header"><h3>ℹ️ School Information</h3></div>
                    <div class="card-body" style="line-height:1.9;font-size:0.9rem;">
                        <div><strong>${escapeHtml(data.school?.name || "")}</strong></div>
                        <div>📍 ${escapeHtml([data.school?.district, data.school?.countryCode].filter(Boolean).join(", "))}</div>
                        <div>📞 ${escapeHtml(data.school?.phoneNumber || "-")}</div>
                        <div>✉️ ${escapeHtml(data.school?.email || "-")}</div>
                        <div style="margin-top:10px;"><span class="badge badge-success">Active School Environment</span></div>
                    </div>
                </div>
            </section>
        `,
        bind: (root) => {
            root.querySelectorAll("[data-jump]").forEach(b => b.addEventListener("click", () => onNavigate(b.dataset.jump)));
        }
    };
}

async function renderStudentsView() {
    let students = [
        { admissionNumber: "STU-2026-001", firstName: "Grace", lastName: "Nankinga", gender: "Female", status: "ACTIVE" },
        { admissionNumber: "STU-2026-002", firstName: "Daniel", lastName: "Kato", gender: "Male", status: "ACTIVE" }
    ];
    if (!authStore.isDemoMode()) {
        try { students = (await apiRequest("/students?size=50")).data.items || []; } catch (err) { showToast(err.message, "error"); }
    }
    return {
        html: `
            <section class="hero-banner"><div><h2>Student Management</h2><p>Register students with auto-generated Admission Numbers and manage enrollments.</p></div></section>
            <div class="grid-2-1">
                <div class="glass-card">
                    <div class="card-header"><h3>🎓 Registered Students (${students.length})</h3></div>
                    <div class="card-body">
                        <div class="table-responsive"><table class="data-table">
                            <thead><tr><th>Admission No.</th><th>Student Name</th><th>Gender</th><th>Status</th></tr></thead>
                            <tbody>${students.map(s => `<tr><td><strong>${escapeHtml(s.admissionNumber)}</strong></td><td>${escapeHtml(s.firstName)} ${escapeHtml(s.lastName)}</td><td>${escapeHtml(s.gender || "-")}</td><td><span class="badge badge-success">${escapeHtml(s.status)}</span></td></tr>`).join("")}</tbody>
                        </table></div>
                    </div>
                </div>
                <div class="glass-card">
                    <div class="card-header"><h3>➕ Register New Student</h3></div>
                    <div class="card-body">
                        <form id="student-form">
                            <div class="form-group"><label class="form-label">First Name <span class="req">*</span></label><input class="form-control" name="firstName" required></div>
                            <div class="form-group"><label class="form-label">Last Name <span class="req">*</span></label><input class="form-control" name="lastName" required></div>
                            <div class="form-group"><label class="form-label">Gender</label><select class="form-control" name="gender"><option>Female</option><option>Male</option></select></div>
                            <div class="form-group"><label class="form-label">Guardian Name</label><input class="form-control" name="guardianName"></div>
                            <div class="form-group"><label class="form-label">Guardian Phone</label><input class="form-control" name="guardianPhone" placeholder="+256 700 ..."></div>
                            <button type="submit" class="btn btn-success btn-block">✔ Save Student</button>
                        </form>
                    </div>
                </div>
            </div>
        `,
        bind: () => {
            document.getElementById("student-form").addEventListener("submit", async (e) => {
                e.preventDefault();
                const payload = Object.fromEntries(new FormData(e.target).entries());
                if (authStore.isDemoMode()) {
                    showModal({ type: "success", title: "Preview Validated", message: `Student ${payload.firstName} ${payload.lastName} ready! Connect Spring Boot to persist.` });
                    return;
                }
                try {
                    const res = await apiRequest("/students", { method: "POST", body: JSON.stringify(payload) });
                    showModal({ type: "success", title: "Student Registered!", message: `Assigned Admission No.: ${res.data.admissionNumber}` });
                    e.target.reset();
                } catch (err) { showModal({ type: "danger", title: "Error", message: err.message }); }
            });
        }
    };
}

async function renderTeachersView() {
    let teachers = [
        { staffNumber: "TNT-TEA-001", firstName: "Daniel", lastName: "Kato", department: "Mathematics", qualification: "B.Sc. Mathematics", employmentStatus: "ACTIVE" }
    ];
    if (!authStore.isDemoMode()) {
        try { teachers = (await apiRequest("/teachers?size=50")).data.items || []; } catch (err) { showToast(err.message, "error"); }
    }
    return {
        html: `
            <section class="hero-banner"><div><h2>Teacher Management</h2><p>Register staff with auto-generated Staff IDs and manage subject assignments.</p></div></section>
            <div class="grid-2-1">
                <div class="glass-card">
                    <div class="card-header"><h3>👨‍🏫 Teaching Staff (${teachers.length})</h3></div>
                    <div class="card-body">
                        <div class="table-responsive"><table class="data-table">
                            <thead><tr><th>Staff ID</th><th>Full Name</th><th>Department</th><th>Qualification</th><th>Status</th></tr></thead>
                            <tbody>${teachers.map(t => `<tr><td><strong>${escapeHtml(t.staffNumber)}</strong></td><td>${escapeHtml(t.firstName)} ${escapeHtml(t.lastName)}</td><td>${escapeHtml(t.department || "-")}</td><td>${escapeHtml(t.qualification || "-")}</td><td><span class="badge badge-success">${escapeHtml(t.employmentStatus)}</span></td></tr>`).join("")}</tbody>
                        </table></div>
                    </div>
                </div>
                <div class="glass-card">
                    <div class="card-header"><h3>➕ Add New Teacher</h3></div>
                    <div class="card-body">
                        <form id="teacher-form">
                            <div class="form-group"><label class="form-label">First Name <span class="req">*</span></label><input class="form-control" name="firstName" required></div>
                            <div class="form-group"><label class="form-label">Last Name <span class="req">*</span></label><input class="form-control" name="lastName" required></div>
                            <div class="form-group"><label class="form-label">Department</label><input class="form-control" name="department" placeholder="e.g. Mathematics"></div>
                            <div class="form-group"><label class="form-label">Qualification</label><input class="form-control" name="qualification" placeholder="e.g. B.Sc. Education"></div>
                            <div class="form-group"><label class="form-label">Email</label><input class="form-control" type="email" name="email"></div>
                            <button type="submit" class="btn btn-success btn-block">✔ Save Teacher</button>
                        </form>
                    </div>
                </div>
            </div>
        `,
        bind: () => {
            document.getElementById("teacher-form").addEventListener("submit", async (e) => {
                e.preventDefault();
                const payload = Object.fromEntries(new FormData(e.target).entries());
                if (authStore.isDemoMode()) {
                    showToast("Preview Mode: teacher form validated!", "info");
                    return;
                }
                try {
                    const res = await apiRequest("/teachers", { method: "POST", body: JSON.stringify(payload) });
                    showModal({ type: "success", title: "Teacher Registered!", message: `Assigned Staff ID: ${res.data.staffNumber}` });
                    e.target.reset();
                } catch (err) { showModal({ type: "danger", title: "Error", message: err.message }); }
            });
        }
    };
}

async function renderClassesView() {
    let units = [{ unitCode: "P5-A", unitName: "Primary Five", unitType: "CLASS", streamName: "A", capacity: 45, status: "ACTIVE" }];
    if (!authStore.isDemoMode()) {
        try { units = (await apiRequest("/academic-units")).data || []; } catch (err) { showToast(err.message, "error"); }
    }
    return {
        html: `
            <section class="hero-banner"><div><h2>Class & Academic Unit Management</h2><p>Organize classes, streams, departments, programmes, and capacities.</p></div></section>
            <div class="grid-2-1">
                <div class="glass-card"><div class="card-header"><h3>🏛️ Classes & Units</h3></div><div class="card-body">
                    <div class="table-responsive"><table class="data-table">
                        <thead><tr><th>Code</th><th>Name</th><th>Type</th><th>Stream</th><th>Capacity</th><th>Status</th></tr></thead>
                        <tbody>${units.map(u => `<tr><td><strong>${escapeHtml(u.unitCode)}</strong></td><td>${escapeHtml(u.unitName)}</td><td>${escapeHtml(u.unitType)}</td><td>${escapeHtml(u.streamName || "-")}</td><td>${u.capacity ?? "-"}</td><td><span class="badge badge-success">${escapeHtml(u.status)}</span></td></tr>`).join("")}</tbody>
                    </table></div>
                </div></div>
                <div class="glass-card"><div class="card-header"><h3>➕ Add New Class</h3></div><div class="card-body">
                    <form id="class-form">
                        <div class="form-group"><label class="form-label">Class Code <span class="req">*</span></label><input class="form-control" name="unitCode" required placeholder="e.g. P5-A"></div>
                        <div class="form-group"><label class="form-label">Class Name <span class="req">*</span></label><input class="form-control" name="unitName" required placeholder="e.g. Primary Five"></div>
                        <div class="form-group"><label class="form-label">Unit Type</label><select class="form-control" name="unitType"><option value="CLASS">Class</option><option value="STREAM">Stream</option><option value="DEPARTMENT">Department</option><option value="PROGRAMME">Programme</option></select></div>
                        <div class="form-group"><label class="form-label">Stream</label><input class="form-control" name="streamName" placeholder="A"></div>
                        <div class="form-group"><label class="form-label">Capacity</label><input class="form-control" type="number" name="capacity" value="45" min="1"></div>
                        <button type="submit" class="btn btn-success btn-block">✔ Save Class</button>
                    </form>
                </div></div>
            </div>
        `,
        bind: () => {
            document.getElementById("class-form").addEventListener("submit", async (e) => {
                e.preventDefault();
                const payload = Object.fromEntries(new FormData(e.target).entries());
                payload.capacity = Number(payload.capacity);
                if (authStore.isDemoMode()) { showToast("Preview Mode: Class form validated!", "info"); return; }
                try {
                    await apiRequest("/academic-units", { method: "POST", body: JSON.stringify(payload) });
                    showToast("Class created successfully!", "success");
                    e.target.reset();
                } catch (err) { showModal({ type: "danger", title: "Error", message: err.message }); }
            });
        }
    };
}

async function renderSubjectsView() {
    let subjects = [{ subjectCode: "MAT-001", subjectName: "Mathematics", category: "CORE", caWeightPercentage: 40, examWeightPercentage: 60, status: "ACTIVE" }];
    if (!authStore.isDemoMode()) {
        try { subjects = (await apiRequest("/subjects")).data || []; } catch (err) { showToast(err.message, "error"); }
    }
    return {
        html: `
            <section class="hero-banner"><div><h2>Subject Management</h2><p>Configure subjects, categories (Core/Elective/Optional), and CA/Exam weighting (must total 100%).</p></div></section>
            <div class="grid-2-1">
                <div class="glass-card"><div class="card-header"><h3>📚 Subjects List</h3></div><div class="card-body">
                    <div class="table-responsive"><table class="data-table">
                        <thead><tr><th>Code</th><th>Subject</th><th>Category</th><th>CA / Exam %</th><th>Status</th></tr></thead>
                        <tbody>${subjects.map(s => `<tr><td><strong>${escapeHtml(s.subjectCode)}</strong></td><td>${escapeHtml(s.subjectName)}</td><td><span class="badge badge-info">${escapeHtml(s.category)}</span></td><td>${s.caWeightPercentage}% / ${s.examWeightPercentage}%</td><td><span class="badge badge-success">${escapeHtml(s.status)}</span></td></tr>`).join("")}</tbody>
                    </table></div>
                </div></div>
                <div class="glass-card"><div class="card-header"><h3>➕ Add New Subject</h3></div><div class="card-body">
                    <form id="subject-form">
                        <div class="form-group"><label class="form-label">Subject Code <span class="req">*</span></label><input class="form-control" name="subjectCode" required placeholder="MAT-001"></div>
                        <div class="form-group"><label class="form-label">Subject Name <span class="req">*</span></label><input class="form-control" name="subjectName" required placeholder="Mathematics"></div>
                        <div class="form-group"><label class="form-label">Category</label><select class="form-control" name="category"><option value="CORE">Core</option><option value="ELECTIVE">Elective</option><option value="OPTIONAL">Optional</option></select></div>
                        <div class="form-grid">
                            <div class="form-group"><label class="form-label">CA Weight %</label><input class="form-control" type="number" name="caWeightPercentage" value="40"></div>
                            <div class="form-group"><label class="form-label">Exam Weight %</label><input class="form-control" type="number" name="examWeightPercentage" value="60"></div>
                        </div>
                        <button type="submit" class="btn btn-success btn-block">✔ Save Subject</button>
                    </form>
                </div></div>
            </div>
        `,
        bind: () => {
            document.getElementById("subject-form").addEventListener("submit", async (e) => {
                e.preventDefault();
                const payload = Object.fromEntries(new FormData(e.target).entries());
                payload.caWeightPercentage = Number(payload.caWeightPercentage);
                payload.examWeightPercentage = Number(payload.examWeightPercentage);
                if (payload.caWeightPercentage + payload.examWeightPercentage !== 100) {
                    showModal({ type: "danger", title: "Validation Error", message: "CA Weight + Exam Weight must total exactly 100%." });
                    return;
                }
                if (authStore.isDemoMode()) { showToast("Preview Mode: Subject validated!", "info"); return; }
                try {
                    await apiRequest("/subjects", { method: "POST", body: JSON.stringify(payload) });
                    showToast("Subject saved successfully!", "success");
                    e.target.reset();
                } catch (err) { showModal({ type: "danger", title: "Error", message: err.message }); }
            });
        }
    };
}

<<<<<<< HEAD
async function renderExamsView() {
    return {
        html: `
            <section class="hero-banner"><div><h2>Examination Management</h2><p>Schedule Physical and Online examinations with automatic class conflict detection.</p></div></section>
            <div class="glass-card"><div class="card-header"><h3>📝 Examinations</h3></div><div class="card-body">
                <p style="margin:0;color:#415a77;">Connected to <code>GET/POST /api/v1/examinations</code> and <code>POST /api/v1/examinations/{id}/publish</code>.</p>
=======
async function renderAttendanceView() {
    return {
        html: `
            <section class="hero-banner"><div><h2>Attendance Register</h2><p>Capture daily class/subject attendance with Present, Absent, and Late tracking.</p></div></section>
            <div class="glass-card"><div class="card-header"><h3>✅ Daily Attendance Summary</h3></div><div class="card-body">
                <p style="margin:0;color:#415a77;">Connected to <code>POST /api/v1/attendance/sessions</code> and <code>POST /api/v1/attendance/sessions/{id}/records</code> with automatic duplicate prevention and percentage calculation.</p>
>>>>>>> feature/school-admin-examinations-ui
            </div></div>
        `
    };
}

<<<<<<< HEAD
=======
async function renderResultsReportCardsView() {
    const school = authStore.getUser()?.institution || { name: "T & T Junior School", district: "Kampala", motto: "Together for Academic Excellence" };
    return {
        html: `
            <section class="hero-banner"><div><h2>Results & Report Cards</h2><p>Automated weighted grading engine and official PDF Student Report Cards.</p></div></section>
            <div class="glass-card">
                <div class="card-header"><h3>👁️ Official Report Card Preview</h3></div>
                <div class="card-body">
                    <div class="preview-sheet">
                        <div class="preview-header">
                            <img src="${APP_CONFIG.BRAND_LOGO_PATH}" alt="STAR PLATFORM">
                            <div style="text-align:center;flex:1;">
                                <h3 style="margin:0;color:#0d47a1;">${escapeHtml(school.name)}</h3>
                                <div style="font-size:0.82rem;color:#415a77;">${escapeHtml(school.district || "Kampala")}, Uganda</div>
                                <div style="font-style:italic;color:#d50000;font-size:0.84rem;">"${escapeHtml(school.motto || "Together for Academic Excellence")}"</div>
                            </div>
                        </div>
                        <div class="table-responsive"><table class="data-table">
                            <thead><tr><th>Subject</th><th>Test 1 (30)</th><th>Test 2 (30)</th><th>Exam (40)</th><th>Total (100)</th><th>Grade</th><th>Remarks</th></tr></thead>
                            <tbody>
                                <tr><td>Mathematics</td><td>28</td><td>30</td><td>38</td><td><strong>96</strong></td><td><span class="badge badge-success">A</span></td><td>Excellent</td></tr>
                                <tr><td>English</td><td>26</td><td>28</td><td>36</td><td><strong>90</strong></td><td><span class="badge badge-success">A</span></td><td>Very Good</td></tr>
                                <tr><td>Science</td><td>27</td><td>26</td><td>35</td><td><strong>88</strong></td><td><span class="badge badge-info">B</span></td><td>Good</td></tr>
                            </tbody>
                        </table></div>
                    </div>
                </div>
            </div>
        `
    };
}

>>>>>>> feature/school-admin-examinations-ui
async function renderFinanceView() {
    let summary = { totalIncome: 45250000, totalExpenses: 32680000, netBalance: 12570000, pendingFees: 3200000, collectionRatePercent: 76.3, currencyCode: "UGX" };
    if (!authStore.isDemoMode()) {
        try { summary = (await apiRequest("/finance/summary")).data; } catch (err) { showToast(err.message, "error"); }
    }
    return {
        html: `
            <section class="hero-banner"><div><h2>School Finance (UGX)</h2><p>Track tuition fees, Mobile Money / Cash / Bank payments, expenses, and PDF receipts.</p></div></section>
            <section class="kpi-grid">
                <div class="kpi-card blue"><div class="kpi-icon">💰</div><div><div class="kpi-value">UGX ${Number(summary.totalIncome).toLocaleString()}</div><div class="kpi-label">Total Income</div></div></div>
                <div class="kpi-card green"><div class="kpi-icon">📉</div><div><div class="kpi-value">UGX ${Number(summary.totalExpenses).toLocaleString()}</div><div class="kpi-label">Total Expenses</div></div></div>
                <div class="kpi-card red"><div class="kpi-icon">🧮</div><div><div class="kpi-value">UGX ${Number(summary.netBalance).toLocaleString()}</div><div class="kpi-label">Net Balance</div></div></div>
                <div class="kpi-card purple"><div class="kpi-icon">⏳</div><div><div class="kpi-value">UGX ${Number(summary.pendingFees).toLocaleString()}</div><div class="kpi-label">Pending Fees (${summary.collectionRatePercent}% Paid)</div></div></div>
            </section>
        `
    };
}

async function renderLibraryView() {
    let books = [{ title: "Clean Code", author: "Robert C. Martin", isbn: "978-0132350884", resourceType: "PHYSICAL_BOOK", totalCopies: 10, availableCopies: 10 }];
    if (!authStore.isDemoMode()) {
        try { books = (await apiRequest("/library/resources")).data || []; } catch (err) { showToast(err.message, "error"); }
    }
    return {
        html: `
            <section class="hero-banner"><div><h2>Library Management</h2><p>Manage physical books, digital e-books, borrowing records, and overdue fines.</p></div></section>
            <div class="glass-card"><div class="card-header"><h3>📖 Library Catalogue (${books.length})</h3></div><div class="card-body">
                <div class="table-responsive"><table class="data-table">
                    <thead><tr><th>Title</th><th>Author</th><th>ISBN</th><th>Type</th><th>Available / Total</th></tr></thead>
                    <tbody>${books.map(b => `<tr><td><strong>${escapeHtml(b.title)}</strong></td><td>${escapeHtml(b.author || "-")}</td><td>${escapeHtml(b.isbn || "-")}</td><td>${escapeHtml(b.resourceType)}</td><td><span class="badge badge-success">${b.availableCopies} / ${b.totalCopies}</span></td></tr>`).join("")}</tbody>
                </table></div>
            </div></div>
        `
    };
}

async function renderNotificationsView() {
    return {
        html: `
            <section class="hero-banner"><div><h2>Notifications & Communication</h2><p>Compose announcements for Students, Teachers, or the entire school.</p></div></section>
            <div class="glass-card"><div class="card-header"><h3>📢 Send Announcement</h3></div><div class="card-body">
                <form id="announce-form">
                    <div class="form-group"><label class="form-label">Title <span class="req">*</span></label><input class="form-control" name="title" required placeholder="Next Term Fees Reminder"></div>
                    <div class="form-group"><label class="form-label">Audience</label><select class="form-control" name="targetAudience"><option value="ALL_SCHOOL">All Students & Staff</option><option value="STUDENTS">Students Only</option><option value="TEACHERS">Teachers Only</option></select></div>
                    <div class="form-group"><label class="form-label">Message <span class="req">*</span></label><textarea class="form-control" rows="4" name="message" required></textarea></div>
                    <button type="submit" class="btn btn-primary">📤 Send Announcement</button>
                </form>
            </div></div>
        `,
        bind: () => {
            document.getElementById("announce-form").addEventListener("submit", async (e) => {
                e.preventDefault();
                const payload = Object.fromEntries(new FormData(e.target).entries());
                if (authStore.isDemoMode()) { showToast("Preview Mode: Announcement validated!", "info"); return; }
                try {
                    await apiRequest("/notifications/announcements", { method: "POST", body: JSON.stringify(payload) });
                    showToast("Announcement broadcast successfully!", "success");
                    e.target.reset();
                } catch (err) { showModal({ type: "danger", title: "Error", message: err.message }); }
            });
        }
    };
}

async function renderSchoolSettingsView() {
    const school = authStore.getUser()?.institution || {};
    return {
        html: `
            <section class="hero-banner"><div><h2>School Settings & Branding</h2><p>Customize your school motto, contact details, logo, and gallery photos.</p></div></section>
            <div class="glass-card"><div class="card-header"><h3>⚙️ Update Own School Profile</h3></div><div class="card-body">
                <form id="branding-form" class="form-grid">
                    <div class="form-group full-width"><label class="form-label">School Motto</label><input class="form-control" name="motto" value="${escapeHtml(school.motto || "")}"></div>
                    <div class="form-group"><label class="form-label">Email</label><input class="form-control" type="email" name="email" value="${escapeHtml(school.email || "")}"></div>
                    <div class="form-group"><label class="form-label">Phone</label><input class="form-control" name="phoneNumber" value="${escapeHtml(school.phoneNumber || "")}"></div>
                    <div class="form-group"><label class="form-label">District</label><input class="form-control" name="district" value="${escapeHtml(school.district || "")}"></div>
                    <div class="form-group"><label class="form-label">Website</label><input class="form-control" name="website" value="${escapeHtml(school.website || "")}"></div>
                    <div class="form-actions full-width"><button type="submit" class="btn btn-primary">💾 Save Changes</button></div>
                </form>
            </div></div>
        `,
        bind: () => {
            document.getElementById("branding-form").addEventListener("submit", async (e) => {
                e.preventDefault();
                if (authStore.isDemoMode()) { showToast("Preview Mode: Branding changes validated!", "info"); return; }
                try {
                    await apiRequest("/institutions/current/branding", { method: "PATCH", body: JSON.stringify(Object.fromEntries(new FormData(e.target).entries())) });
                    showToast("School branding updated!", "success");
                } catch (err) { showModal({ type: "danger", title: "Error", message: err.message }); }
            });
        }
    };
}

async function renderSchoolSupportView() {
    return {
        html: `
            <section class="hero-banner"><div><h2>Help & Support</h2><p>Submit a support ticket directly to the STAR PLATFORM support team.</p></div></section>
            <div class="glass-card"><div class="card-header"><h3>🎧 Create Support Ticket</h3></div><div class="card-body">
                <form id="ticket-form">
                    <div class="form-group"><label class="form-label">Category</label><select class="form-control" name="category"><option>Technical Issue</option><option>Report Card Issue</option><option>Billing & Subscription</option><option>Account Access</option></select></div>
                    <div class="form-group"><label class="form-label">Subject <span class="req">*</span></label><input class="form-control" name="subject" required></div>
                    <div class="form-group"><label class="form-label">Description <span class="req">*</span></label><textarea class="form-control" rows="4" name="description" required></textarea></div>
                    <button type="submit" class="btn btn-primary">📤 Submit Ticket</button>
                </form>
            </div></div>
        `,
        bind: () => {
            document.getElementById("ticket-form").addEventListener("submit", async (e) => {
                e.preventDefault();
                if (authStore.isDemoMode()) { showToast("Preview Mode: Support ticket validated!", "info"); return; }
                try {
                    const res = await apiRequest("/support/tickets", { method: "POST", body: JSON.stringify(Object.fromEntries(new FormData(e.target).entries())) });
                    showModal({ type: "success", title: "Ticket Submitted", message: `Reference Number: ${res.data.referenceNumber}` });
                    e.target.reset();
                } catch (err) { showModal({ type: "danger", title: "Error", message: err.message }); }
            });
        }
    };
}
