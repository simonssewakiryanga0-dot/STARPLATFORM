import { apiRequest } from "../core/apiClient.js";
import { authStore } from "../core/authStore.js";
import { escapeHtml } from "../components/modal.js";
import { showToast } from "../components/toast.js";

const RESOURCE_TYPES = [
    { value: "PHYSICAL_BOOK", label: "Physical Book", digital: false },
    { value: "EBOOK", label: "E-Book", digital: true },
    { value: "PDF", label: "PDF Document", digital: true },
    { value: "DOCUMENT", label: "Study Document", digital: true },
    { value: "VIDEO", label: "Video Resource", digital: true }
];

const RETURN_CONDITIONS = ["Good", "Fair", "Damaged", "Worn", "Lost"];

function todayIsoDate() {
    const now = new Date();
    const y = now.getFullYear();
    const m = String(now.getMonth() + 1).padStart(2, "0");
    const d = String(now.getDate()).padStart(2, "0");
    return `${y}-${m}-${d}`;
}

function addDaysIso(isoDate, days) {
    const dt = new Date(`${isoDate}T00:00:00`);
    dt.setDate(dt.getDate() + days);
    const y = dt.getFullYear();
    const m = String(dt.getMonth() + 1).padStart(2, "0");
    const d = String(dt.getDate()).padStart(2, "0");
    return `${y}-${m}-${d}`;
}

function daysBetweenIso(fromIso, toIso) {
    if (!fromIso || !toIso) return 0;
    const a = new Date(`${fromIso}T00:00:00`);
    const b = new Date(`${toIso}T00:00:00`);
    return Math.round((b - a) / 86400000);
}

function formatUgx(amount) {
    const n = Number(amount || 0);
    return `UGX ${n.toLocaleString("en-US", { maximumFractionDigits: 2 })}`;
}

function getResourceTypeMeta(type) {
    return RESOURCE_TYPES.find((t) => t.value === type) || { value: type || "PHYSICAL_BOOK", label: type || "Physical Book", digital: false };
}

function resourceTypeBadge(type) {
    const meta = getResourceTypeMeta(type);
    const cls = meta.digital ? "badge-info" : "badge-success";
    return `<span class="badge ${cls}">${escapeHtml(meta.label)}</span>`;
}

function isBorrowingOverdue(borrowing) {
    if (!borrowing) return false;
    if (borrowing.status === "OVERDUE") return true;
    if (borrowing.status === "ISSUED" && borrowing.dueDate && borrowing.dueDate < todayIsoDate()) {
        return true;
    }
    return false;
}

function borrowingStatusBadge(borrowing) {
    const today = todayIsoDate();
    if (borrowing.status === "RETURNED") {
        const lateDays = borrowing.returnDate && borrowing.dueDate
            ? Math.max(0, daysBetweenIso(borrowing.dueDate, borrowing.returnDate))
            : 0;
        const lateTag = lateDays > 0 ? ` <span class="badge badge-warning">Returned ${lateDays}d late</span>` : "";
        return `<span class="badge badge-success">Returned</span>${lateTag}`;
    }
    if (borrowing.status === "LOST") {
        return `<span class="badge badge-danger">Lost</span>`;
    }
    if (borrowing.status === "OVERDUE") {
        const overdueDays = borrowing.dueDate ? Math.max(0, daysBetweenIso(borrowing.dueDate, today)) : 0;
        return `<span class="badge badge-danger">Overdue${overdueDays > 0 ? ` (${overdueDays}d)` : ""}</span>`;
    }
    if (borrowing.dueDate && borrowing.dueDate < today) {
        const overdueDays = Math.max(1, daysBetweenIso(borrowing.dueDate, today));
        return `<span class="badge badge-warning">Issued</span> <span class="badge badge-danger">Overdue (${overdueDays}d)</span>`;
    }
    return `<span class="badge badge-info">Issued</span>`;
}

/**
 * Interactive School Admin Library Module.
 * Uses ONLY verified existing Spring Boot REST endpoints under /api/v1:
 *  - GET  /api/v1/library/categories
 *  - POST /api/v1/library/categories
 *  - GET  /api/v1/library/resources
 *  - POST /api/v1/library/resources
 *  - GET  /api/v1/library/borrowings
 *  - POST /api/v1/library/borrowings/issue
 *  - POST /api/v1/library/borrowings/{id}/return
 *  - GET  /api/v1/students?status=ACTIVE&size=100
 */
export async function renderLibraryView() {
    const user = authStore.getUser();
    const schoolName = user?.institution?.name || "Your School";

    if (authStore.isDemoMode() || !authStore.getAccessToken()) {
        return {
            html: `
                <section class="hero-banner">
                    <div>
                        <h2>Library Management — ${escapeHtml(schoolName)}</h2>
                        <p>Manage physical books, digital learning resources, student borrowing, returns, and overdue fines.</p>
                    </div>
                </section>
                <div class="glass-card">
                    <div class="card-header"><h3>Live Backend Login Required</h3></div>
                    <div class="card-body">
                        <div class="library-alert warning" role="alert">
                            Sign in with a live School Admin or Librarian account connected to the Spring Boot backend to manage library resources, student loans, returns, and overdue fines for your school.
                        </div>
                    </div>
                </div>
            `
        };
    }

    const today = todayIsoDate();
    const defaultDueDate = addDaysIso(today, 14);

    return {
        html: `
            <section class="hero-banner">
                <div>
                    <h2>Library Management</h2>
                    <p>Manage physical books, digital resources, student issue/return tracking, and overdue fines for ${escapeHtml(schoolName)} (strictly isolated to your school).</p>
                </div>
                <button type="button" class="btn btn-ghost" id="lib-refresh-btn">🔄 Refresh All</button>
            </section>

            <section class="kpi-grid" aria-live="polite">
                <div class="kpi-card blue"><div class="kpi-icon">📚</div><div><div class="kpi-value" id="lib-kpi-resources">0</div><div class="kpi-label" id="lib-kpi-resources-sub">Catalog Resources</div></div></div>
                <div class="kpi-card green"><div class="kpi-icon">✅</div><div><div class="kpi-value" id="lib-kpi-copies">0 / 0</div><div class="kpi-label">Available / Total Copies</div></div></div>
                <div class="kpi-card orange"><div class="kpi-icon">📤</div><div><div class="kpi-value" id="lib-kpi-active">0</div><div class="kpi-label">Active Student Loans</div></div></div>
                <div class="kpi-card red"><div class="kpi-icon">⏰</div><div><div class="kpi-value" id="lib-kpi-overdue">0</div><div class="kpi-label" id="lib-kpi-fines">Overdue • UGX 0 Fines</div></div></div>
            </section>

            <div id="lib-banner-area"></div>

            <div class="library-tabs" role="tablist" aria-label="Library Sections">
                <button type="button" class="library-tab active" data-lib-tab="catalog" role="tab" aria-selected="true">📖 Library Catalog</button>
                <button type="button" class="library-tab" data-lib-tab="add" role="tab" aria-selected="false">➕ Add Resource &amp; Categories</button>
                <button type="button" class="library-tab" data-lib-tab="circulation" role="tab" aria-selected="false">🔄 Issue &amp; Return</button>
                <button type="button" class="library-tab" data-lib-tab="history" role="tab" aria-selected="false">📋 Borrowing History &amp; Overdue</button>
            </div>

            <!-- TAB 1: Library Catalog -->
            <div class="library-panel" data-lib-panel="catalog">
                <div class="glass-card">
                    <div class="card-header">
                        <h3>📖 School Library Catalog</h3>
                        <span class="badge badge-info" id="lib-catalog-count-badge">0 resources</span>
                    </div>
                    <div class="card-body">
                        <div class="toolbar">
                            <div class="toolbar-filters">
                                <input class="form-control" id="lib-cat-search" placeholder="Search title, author, ISBN, or shelf..." style="max-width:280px;">
                                <select class="form-control" id="lib-cat-filter-category" style="max-width:200px;">
                                    <option value="">All Categories</option>
                                </select>
                                <select class="form-control" id="lib-cat-filter-type" style="max-width:180px;">
                                    <option value="">All Resource Types</option>
                                    ${RESOURCE_TYPES.map((t) => `<option value="${t.value}">${escapeHtml(t.label)}</option>`).join("")}
                                </select>
                                <select class="form-control" id="lib-cat-filter-avail" style="max-width:180px;">
                                    <option value="">All Availability</option>
                                    <option value="AVAILABLE">Available Copies Only</option>
                                    <option value="OUT">Out of Stock (0)</option>
                                </select>
                            </div>
                        </div>
                        <div id="lib-catalog-table-container">
                            <div class="empty-state">Loading library catalog...</div>
                        </div>
                    </div>
                </div>
            </div>

            <!-- TAB 2: Add Resource & Manage Categories -->
            <div class="library-panel" data-lib-panel="add" style="display:none;">
                <div class="grid-2">
                    <div class="glass-card">
                        <div class="card-header"><h3>➕ Add Physical Book or Digital Resource</h3></div>
                        <div class="card-body">
                            <form id="lib-resource-form" novalidate>
                                <div class="form-group">
                                    <label class="form-label" for="lib-res-title">Title <span class="req">*</span></label>
                                    <input class="form-control" id="lib-res-title" name="title" maxlength="255" required placeholder="e.g. New General Mathematics Book 1">
                                </div>

                                <div class="form-grid">
                                    <div class="form-group">
                                        <label class="form-label" for="lib-res-type">Resource Type <span class="req">*</span></label>
                                        <select class="form-control" id="lib-res-type" name="resourceType" required>
                                            ${RESOURCE_TYPES.map((t) => `<option value="${t.value}">${escapeHtml(t.label)}</option>`).join("")}
                                        </select>
                                    </div>
                                    <div class="form-group">
                                        <label class="form-label" for="lib-res-category">Category (Optional)</label>
                                        <select class="form-control" id="lib-res-category" name="categoryId">
                                            <option value="">Uncategorized</option>
                                        </select>
                                    </div>
                                </div>

                                <div id="lib-digital-note" class="library-info-note" style="display:none;">
                                    Digital resource metadata (title, author, category, copies/licenses, and description) is saved directly to your school's catalog. Direct file upload storage is not yet exposed by the backend API.
                                </div>

                                <div class="form-grid">
                                    <div class="form-group">
                                        <label class="form-label" for="lib-res-author">Author</label>
                                        <input class="form-control" id="lib-res-author" name="author" maxlength="200" placeholder="e.g. J.B. Channon">
                                    </div>
                                    <div class="form-group">
                                        <label class="form-label" for="lib-res-isbn">ISBN / Reference Code</label>
                                        <input class="form-control" id="lib-res-isbn" name="isbn" maxlength="60" placeholder="e.g. 978-0582089631">
                                    </div>
                                </div>

                                <div class="form-grid">
                                    <div class="form-group">
                                        <label class="form-label" for="lib-res-publisher">Publisher</label>
                                        <input class="form-control" id="lib-res-publisher" name="publisher" maxlength="150" placeholder="e.g. Longman">
                                    </div>
                                    <div class="form-group">
                                        <label class="form-label" for="lib-res-year">Publication Year</label>
                                        <input class="form-control" type="number" id="lib-res-year" name="publicationYear" min="1400" max="2100" placeholder="2024">
                                    </div>
                                </div>

                                <div class="form-grid">
                                    <div class="form-group">
                                        <label class="form-label" for="lib-res-shelf">Shelf Location / Access Location</label>
                                        <input class="form-control" id="lib-res-shelf" name="shelfLocation" maxlength="100" placeholder="e.g. Shelf A-03">
                                    </div>
                                    <div class="form-group">
                                        <label class="form-label" for="lib-res-copies">Total Copies <span class="req">*</span></label>
                                        <input class="form-control" type="number" id="lib-res-copies" name="totalCopies" min="1" step="1" value="1" required>
                                    </div>
                                </div>

                                <div class="form-group">
                                    <label class="form-label" for="lib-res-desc">Description / Notes</label>
                                    <textarea class="form-control" id="lib-res-desc" name="description" rows="2" placeholder="Optional edition notes, syllabus level, or digital access description"></textarea>
                                </div>

                                <button type="submit" class="btn btn-primary btn-block" id="lib-res-submit-btn">💾 Save Library Resource</button>
                            </form>
                        </div>
                    </div>

                    <div class="glass-card">
                        <div class="card-header">
                            <h3>🏷️ Library Categories</h3>
                            <span class="badge badge-info" id="lib-categories-count-badge">0 categories</span>
                        </div>
                        <div class="card-body">
                            <form id="lib-category-form" novalidate style="margin-bottom:18px;">
                                <div class="form-group">
                                    <label class="form-label" for="lib-new-cat-name">Category Name <span class="req">*</span></label>
                                    <input class="form-control" id="lib-new-cat-name" name="categoryName" maxlength="150" required placeholder="e.g. Sciences, Literature, Digital Guides">
                                </div>
                                <div class="form-group">
                                    <label class="form-label" for="lib-new-cat-desc">Description</label>
                                    <input class="form-control" id="lib-new-cat-desc" name="description" placeholder="Optional category description">
                                </div>
                                <button type="submit" class="btn btn-primary btn-block" id="lib-cat-submit-btn">➕ Create Category</button>
                            </form>

                            <div id="lib-categories-table-container">
                                <div class="empty-state">Loading categories...</div>
                            </div>
                        </div>
                    </div>
                </div>
            </div>

            <!-- TAB 3: Issue & Return Books -->
            <div class="library-panel" data-lib-panel="circulation" style="display:none;">
                <div class="grid-2">
                    <div class="glass-card">
                        <div class="card-header"><h3>📤 Issue Resource to Student</h3></div>
                        <div class="card-body">
                            <form id="lib-issue-form" novalidate>
                                <div class="form-group">
                                    <label class="form-label" for="lib-issue-resource">Available Resource <span class="req">*</span></label>
                                    <select class="form-control" id="lib-issue-resource" name="resourceId" required>
                                        <option value="">Loading resources...</option>
                                    </select>
                                </div>

                                <div class="form-group">
                                    <label class="form-label" for="lib-issue-student">Eligible Active Student <span class="req">*</span></label>
                                    <select class="form-control" id="lib-issue-student" name="studentId" required>
                                        <option value="">Loading students...</option>
                                    </select>
                                </div>

                                <div class="form-grid">
                                    <div class="form-group">
                                        <label class="form-label" for="lib-issue-date">Issue Date</label>
                                        <input class="form-control" type="date" id="lib-issue-date" name="issueDate" value="${today}">
                                    </div>
                                    <div class="form-group">
                                        <label class="form-label" for="lib-issue-due">Due Date <span class="req">*</span></label>
                                        <input class="form-control" type="date" id="lib-issue-due" name="dueDate" value="${defaultDueDate}" required>
                                    </div>
                                </div>

                                <div class="form-group">
                                    <label class="form-label" for="lib-issue-notes">Issue Notes</label>
                                    <input class="form-control" id="lib-issue-notes" name="notes" placeholder="e.g. Copy #2, cover in good condition">
                                </div>

                                <button type="submit" class="btn btn-primary btn-block" id="lib-issue-submit-btn">📤 Issue to Student</button>
                            </form>
                        </div>
                    </div>

                    <div class="glass-card">
                        <div class="card-header"><h3>↩️ Record Book Return</h3></div>
                        <div class="card-body">
                            <form id="lib-return-form" novalidate>
                                <div class="form-group">
                                    <label class="form-label" for="lib-return-borrowing">Active Borrowing Record <span class="req">*</span></label>
                                    <select class="form-control" id="lib-return-borrowing" name="borrowingId" required>
                                        <option value="">No active loans to return</option>
                                    </select>
                                </div>

                                <div id="lib-return-loan-note" class="library-info-note" style="display:none;"></div>

                                <div class="form-grid">
                                    <div class="form-group">
                                        <label class="form-label" for="lib-return-date">Return Date</label>
                                        <input class="form-control" type="date" id="lib-return-date" name="returnDate" value="${today}">
                                    </div>
                                    <div class="form-group">
                                        <label class="form-label" for="lib-return-condition">Return Condition</label>
                                        <select class="form-control" id="lib-return-condition" name="returnCondition">
                                            ${RETURN_CONDITIONS.map((c) => `<option value="${escapeHtml(c)}">${escapeHtml(c)}</option>`).join("")}
                                        </select>
                                    </div>
                                </div>

                                <div class="form-grid">
                                    <div class="form-group">
                                        <label class="form-label" for="lib-return-fine">Fine Override (UGX, Optional)</label>
                                        <input class="form-control" type="number" id="lib-return-fine" name="fineAmount" min="0" step="100" placeholder="Leave blank for automatic backend calculation">
                                    </div>
                                    <div class="form-group">
                                        <label class="form-label" for="lib-return-notes">Return Notes</label>
                                        <input class="form-control" id="lib-return-notes" name="notes" placeholder="Optional condition or fine remarks">
                                    </div>
                                </div>

                                <button type="submit" class="btn btn-success btn-block" id="lib-return-submit-btn">✅ Record Return</button>
                            </form>
                        </div>
                    </div>
                </div>
            </div>

            <!-- TAB 4: Borrowing History & Overdue -->
            <div class="library-panel" data-lib-panel="history" style="display:none;">
                <div class="glass-card">
                    <div class="card-header">
                        <h3>📋 Borrowing History &amp; Overdue Tracking</h3>
                        <span class="badge badge-info" id="lib-history-count-badge">0 records</span>
                    </div>
                    <div class="card-body">
                        <div class="toolbar">
                            <div class="toolbar-filters">
                                <input class="form-control" id="lib-hist-search" placeholder="Search by book title, student name, or admission #..." style="max-width:300px;">
                                <select class="form-control" id="lib-hist-filter-status" style="max-width:210px;">
                                    <option value="">All Borrowings</option>
                                    <option value="ISSUED">Currently Issued</option>
                                    <option value="OVERDUE_ONLY">Overdue Only</option>
                                    <option value="RETURNED">Returned</option>
                                    <option value="LOST">Lost</option>
                                </select>
                            </div>
                        </div>
                        <div id="lib-history-table-container">
                            <div class="empty-state">Loading borrowing history...</div>
                        </div>
                    </div>
                </div>
            </div>
        `,
        bind: (root) => bindLibraryView(root)
    };
}

function bindLibraryView(root) {
    const state = {
        categories: [],
        categoryMap: new Map(),
        resources: [],
        resourceMap: new Map(),
        students: [],
        studentMap: new Map(),
        borrowings: [],
        borrowingMap: new Map(),
        canManageBorrowings: true
    };

    const bannerArea = root.querySelector("#lib-banner-area");
    const refreshBtn = root.querySelector("#lib-refresh-btn");

    // KPIs
    const kpiResources = root.querySelector("#lib-kpi-resources");
    const kpiResourcesSub = root.querySelector("#lib-kpi-resources-sub");
    const kpiCopies = root.querySelector("#lib-kpi-copies");
    const kpiActive = root.querySelector("#lib-kpi-active");
    const kpiOverdue = root.querySelector("#lib-kpi-overdue");
    const kpiFines = root.querySelector("#lib-kpi-fines");

    // Catalog filters & table
    const catCountBadge = root.querySelector("#lib-catalog-count-badge");
    const catSearchInput = root.querySelector("#lib-cat-search");
    const catFilterCategory = root.querySelector("#lib-cat-filter-category");
    const catFilterType = root.querySelector("#lib-cat-filter-type");
    const catFilterAvail = root.querySelector("#lib-cat-filter-avail");
    const catalogTableContainer = root.querySelector("#lib-catalog-table-container");

    // Add Resource form
    const resForm = root.querySelector("#lib-resource-form");
    const resTitleInput = root.querySelector("#lib-res-title");
    const resTypeSelect = root.querySelector("#lib-res-type");
    const resCategorySelect = root.querySelector("#lib-res-category");
    const digitalNote = root.querySelector("#lib-digital-note");
    const resAuthorInput = root.querySelector("#lib-res-author");
    const resIsbnInput = root.querySelector("#lib-res-isbn");
    const resPublisherInput = root.querySelector("#lib-res-publisher");
    const resYearInput = root.querySelector("#lib-res-year");
    const resShelfInput = root.querySelector("#lib-res-shelf");
    const resCopiesInput = root.querySelector("#lib-res-copies");
    const resDescInput = root.querySelector("#lib-res-desc");
    const resSubmitBtn = root.querySelector("#lib-res-submit-btn");

    // Categories form & table
    const catForm = root.querySelector("#lib-category-form");
    const newCatNameInput = root.querySelector("#lib-new-cat-name");
    const newCatDescInput = root.querySelector("#lib-new-cat-desc");
    const catSubmitBtn = root.querySelector("#lib-cat-submit-btn");
    const categoriesCountBadge = root.querySelector("#lib-categories-count-badge");
    const categoriesTableContainer = root.querySelector("#lib-categories-table-container");

    // Issue form
    const issueForm = root.querySelector("#lib-issue-form");
    const issueResourceSelect = root.querySelector("#lib-issue-resource");
    const issueStudentSelect = root.querySelector("#lib-issue-student");
    const issueDateInput = root.querySelector("#lib-issue-date");
    const issueDueInput = root.querySelector("#lib-issue-due");
    const issueNotesInput = root.querySelector("#lib-issue-notes");
    const issueSubmitBtn = root.querySelector("#lib-issue-submit-btn");

    // Return form
    const returnForm = root.querySelector("#lib-return-form");
    const returnBorrowingSelect = root.querySelector("#lib-return-borrowing");
    const returnLoanNote = root.querySelector("#lib-return-loan-note");
    const returnDateInput = root.querySelector("#lib-return-date");
    const returnConditionSelect = root.querySelector("#lib-return-condition");
    const returnFineInput = root.querySelector("#lib-return-fine");
    const returnNotesInput = root.querySelector("#lib-return-notes");
    const returnSubmitBtn = root.querySelector("#lib-return-submit-btn");

    // History filters & table
    const histCountBadge = root.querySelector("#lib-history-count-badge");
    const histSearchInput = root.querySelector("#lib-hist-search");
    const histFilterStatus = root.querySelector("#lib-hist-filter-status");
    const historyTableContainer = root.querySelector("#lib-history-table-container");

    function showBanner(type, message) {
        if (!message) {
            bannerArea.innerHTML = "";
            return;
        }
        bannerArea.innerHTML = `<div class="library-alert ${type}" role="alert">${escapeHtml(message)}</div>`;
    }

    function activateTab(tabName) {
        root.querySelectorAll("[data-lib-tab]").forEach((btn) => {
            const active = btn.dataset.libTab === tabName;
            btn.classList.toggle("active", active);
            btn.setAttribute("aria-selected", active ? "true" : "false");
        });
        root.querySelectorAll("[data-lib-panel]").forEach((panel) => {
            panel.style.display = panel.dataset.libPanel === tabName ? "" : "none";
        });
    }

    function studentLabel(studentId) {
        const s = state.studentMap.get(studentId);
        if (!s) return `Student (${String(studentId || "").slice(0, 8)}...)`;
        return `${s.admissionNumber} — ${s.firstName} ${s.lastName}`;
    }

    function resourceLabel(resourceId) {
        const r = state.resourceMap.get(resourceId);
        if (!r) return `Resource (${String(resourceId || "").slice(0, 8)}...)`;
        return r.title;
    }

    function categoryName(categoryId) {
        if (!categoryId) return "Uncategorized";
        const c = state.categoryMap.get(categoryId);
        return c ? c.categoryName : "Uncategorized";
    }

    function syncDigitalHint() {
        const meta = getResourceTypeMeta(resTypeSelect.value);
        digitalNote.style.display = meta.digital ? "block" : "none";
    }

    function renderKpis() {
        const totalRes = state.resources.length;
        const digitalCount = state.resources.filter((r) => getResourceTypeMeta(r.resourceType).digital).length;
        const physicalCount = totalRes - digitalCount;

        const totalCopies = state.resources.reduce((acc, r) => acc + Number(r.totalCopies || 0), 0);
        const availCopies = state.resources.reduce((acc, r) => acc + Number(r.availableCopies || 0), 0);

        const activeLoans = state.borrowings.filter((b) => b.status !== "RETURNED" && b.status !== "LOST").length;
        const overdueLoans = state.borrowings.filter((b) => isBorrowingOverdue(b)).length;
        const totalFines = state.borrowings.reduce((acc, b) => acc + Number(b.fineAmount || 0), 0);

        kpiResources.textContent = String(totalRes);
        kpiResourcesSub.textContent = `${physicalCount} Physical • ${digitalCount} Digital`;
        kpiCopies.textContent = `${availCopies} / ${totalCopies}`;
        kpiActive.textContent = String(activeLoans);
        kpiOverdue.textContent = String(overdueLoans);
        kpiFines.textContent = `Overdue • ${formatUgx(totalFines)} Recorded Fines`;
    }

    function renderCategoryDropdownsAndTable() {
        const prevFilter = catFilterCategory.value;
        const prevForm = resCategorySelect.value;

        const options = state.categories.map((c) => `
            <option value="${escapeHtml(c.id)}">${escapeHtml(c.categoryName)}</option>
        `).join("");

        catFilterCategory.innerHTML = `<option value="">All Categories</option>` + options;
        resCategorySelect.innerHTML = `<option value="">Uncategorized</option>` + options;

        if (prevFilter && state.categoryMap.has(prevFilter)) catFilterCategory.value = prevFilter;
        if (prevForm && state.categoryMap.has(prevForm)) resCategorySelect.value = prevForm;

        categoriesCountBadge.textContent = `${state.categories.length} ${state.categories.length === 1 ? "category" : "categories"}`;

        if (state.categories.length === 0) {
            categoriesTableContainer.innerHTML = `<div class="empty-state">No library categories yet. Create your first category above (e.g. Sciences, Literature, Digital Guides).</div>`;
            return;
        }

        categoriesTableContainer.innerHTML = `
            <div class="table-responsive">
                <table class="data-table">
                    <thead>
                        <tr><th>Category</th><th>Description</th><th>Resources</th></tr>
                    </thead>
                    <tbody>
                        ${state.categories.map((c) => {
                            const count = state.resources.filter((r) => r.categoryId === c.id).length;
                            return `
                                <tr>
                                    <td><strong>${escapeHtml(c.categoryName)}</strong></td>
                                    <td>${escapeHtml(c.description || "-")}</td>
                                    <td><span class="badge badge-info">${count}</span></td>
                                </tr>
                            `;
                        }).join("")}
                    </tbody>
                </table>
            </div>
        `;
    }

    function renderCatalogTable() {
        const q = (catSearchInput.value || "").trim().toLowerCase();
        const catFilter = catFilterCategory.value;
        const typeFilter = catFilterType.value;
        const availFilter = catFilterAvail.value;

        const filtered = state.resources.filter((r) => {
            if (catFilter && r.categoryId !== catFilter) return false;
            if (typeFilter && r.resourceType !== typeFilter) return false;
            if (availFilter === "AVAILABLE" && Number(r.availableCopies) <= 0) return false;
            if (availFilter === "OUT" && Number(r.availableCopies) > 0) return false;
            if (q) {
                const haystack = [
                    r.title,
                    r.author,
                    r.isbn,
                    r.publisher,
                    r.shelfLocation,
                    categoryName(r.categoryId),
                    getResourceTypeMeta(r.resourceType).label
                ].filter(Boolean).join(" ").toLowerCase();
                if (!haystack.includes(q)) return false;
            }
            return true;
        });

        catCountBadge.textContent = `${filtered.length} ${filtered.length === 1 ? "resource" : "resources"}`;

        if (filtered.length === 0) {
            catalogTableContainer.innerHTML = `
                <div class="empty-state">
                    ${state.resources.length === 0
                        ? "No books or digital resources added to your school's library yet. Open the \"Add Resource & Categories\" tab to add one."
                        : "No catalog items match your search or filters."}
                </div>
            `;
            return;
        }

        catalogTableContainer.innerHTML = `
            <div class="table-responsive">
                <table class="data-table">
                    <thead>
                        <tr>
                            <th>Title &amp; Publisher</th>
                            <th>Author</th>
                            <th>Category</th>
                            <th>Type</th>
                            <th>ISBN / Shelf</th>
                            <th>Availability</th>
                            <th>Action</th>
                        </tr>
                    </thead>
                    <tbody>
                        ${filtered.map((r) => {
                            const hasAvail = Number(r.availableCopies) > 0;
                            const pubLine = [r.publisher, r.publicationYear].filter(Boolean).join(" • ");
                            const isbnShelf = [r.isbn ? `ISBN: ${r.isbn}` : null, r.shelfLocation ? `Shelf: ${r.shelfLocation}` : null].filter(Boolean).join(" | ");
                            return `
                                <tr>
                                    <td>
                                        <strong>${escapeHtml(r.title)}</strong>
                                        ${pubLine ? `<div style="font-size:0.78rem;color:var(--text-muted);">${escapeHtml(pubLine)}</div>` : ""}
                                    </td>
                                    <td>${escapeHtml(r.author || "-")}</td>
                                    <td>${escapeHtml(categoryName(r.categoryId))}</td>
                                    <td>${resourceTypeBadge(r.resourceType)}</td>
                                    <td style="font-size:0.84rem;">${escapeHtml(isbnShelf || "-")}</td>
                                    <td>
                                        <span class="badge ${hasAvail ? "badge-success" : "badge-danger"}">
                                            ${Number(r.availableCopies)} / ${Number(r.totalCopies)} ${hasAvail ? "Available" : "Out"}
                                        </span>
                                    </td>
                                    <td>
                                        <button type="button"
                                                class="btn btn-primary btn-sm lib-quick-issue-btn"
                                                data-resource-id="${escapeHtml(r.id)}"
                                                ${hasAvail ? "" : "disabled"}>
                                            📤 Issue
                                        </button>
                                    </td>
                                </tr>
                            `;
                        }).join("")}
                    </tbody>
                </table>
            </div>
        `;

        catalogTableContainer.querySelectorAll(".lib-quick-issue-btn").forEach((btn) => {
            btn.addEventListener("click", () => {
                const resourceId = btn.dataset.resourceId;
                activateTab("circulation");
                renderIssueResourceSelector(resourceId);
                issueStudentSelect.focus();
            });
        });
    }

    function renderIssueResourceSelector(selectedResourceId = null) {
        const available = state.resources.filter((r) => Number(r.availableCopies) > 0);
        const prev = selectedResourceId || issueResourceSelect.value;

        if (available.length === 0) {
            issueResourceSelect.innerHTML = `<option value="">No available resources in catalog</option>`;
            issueSubmitBtn.disabled = true;
            return;
        }

        issueSubmitBtn.disabled = state.students.length === 0;
        issueResourceSelect.innerHTML = available.map((r) => `
            <option value="${escapeHtml(r.id)}">
                ${escapeHtml(r.title)} (${escapeHtml(getResourceTypeMeta(r.resourceType).label)} — ${r.availableCopies}/${r.totalCopies} avail)
            </option>
        `).join("");

        if (prev && available.some((r) => r.id === prev)) {
            issueResourceSelect.value = prev;
        }
    }

    function syncSelectedReturnLoanNote() {
        const borrowing = state.borrowingMap.get(returnBorrowingSelect.value);
        if (!borrowing) {
            returnLoanNote.style.display = "none";
            return;
        }
        const today = todayIsoDate();
        const retDate = returnDateInput.value || today;
        const overdueDays = borrowing.dueDate ? Math.max(0, daysBetweenIso(borrowing.dueDate, retDate)) : 0;

        returnLoanNote.style.display = "block";
        returnLoanNote.innerHTML = `
            <div><strong>Loan Details:</strong> ${escapeHtml(resourceLabel(borrowing.resourceId))} &rarr; ${escapeHtml(studentLabel(borrowing.studentId))}</div>
            <div>Issued: <strong>${escapeHtml(borrowing.issueDate)}</strong> &nbsp;|&nbsp; Due: <strong>${escapeHtml(borrowing.dueDate)}</strong>
            ${overdueDays > 0
                ? ` &nbsp;|&nbsp; <span class="badge badge-danger">${overdueDays} day${overdueDays === 1 ? "" : "s"} past due</span>`
                : ` &nbsp;|&nbsp; <span class="badge badge-success">On time</span>`}
            </div>
            <div style="font-size:0.8rem;color:var(--text-muted);margin-top:4px;">
                Leave Fine Override blank to let the backend calculate any applicable overdue fine automatically.
            </div>
        `;
    }

    function renderReturnLoanSelector(selectedBorrowingId = null) {
        const active = state.borrowings.filter((b) => b.status !== "RETURNED");
        const prev = selectedBorrowingId || returnBorrowingSelect.value;

        if (active.length === 0) {
            returnBorrowingSelect.innerHTML = `<option value="">No active borrowings pending return</option>`;
            returnSubmitBtn.disabled = true;
            returnLoanNote.style.display = "none";
            return;
        }

        returnSubmitBtn.disabled = false;
        returnBorrowingSelect.innerHTML = active.map((b) => {
            const overdueTag = isBorrowingOverdue(b) ? " [OVERDUE]" : "";
            return `
                <option value="${escapeHtml(b.id)}">
                    ${escapeHtml(resourceLabel(b.resourceId))} — ${escapeHtml(studentLabel(b.studentId))} (Due ${escapeHtml(b.dueDate)})${overdueTag}
                </option>
            `;
        }).join("");

        if (prev && active.some((b) => b.id === prev)) {
            returnBorrowingSelect.value = prev;
        }
        syncSelectedReturnLoanNote();
    }

    function renderBorrowingHistoryTable() {
        if (!state.canManageBorrowings) {
            histCountBadge.textContent = "Restricted";
            historyTableContainer.innerHTML = `<div class="empty-state">Your account role does not have permission to view school borrowing records.</div>`;
            return;
        }

        const q = (histSearchInput.value || "").trim().toLowerCase();
        const statusFilter = histFilterStatus.value;

        const filtered = state.borrowings.filter((b) => {
            if (statusFilter === "OVERDUE_ONLY" && !isBorrowingOverdue(b)) return false;
            if (statusFilter && statusFilter !== "OVERDUE_ONLY" && b.status !== statusFilter) return false;
            if (q) {
                const haystack = [
                    resourceLabel(b.resourceId),
                    studentLabel(b.studentId),
                    b.status,
                    b.returnCondition,
                    b.notes
                ].filter(Boolean).join(" ").toLowerCase();
                if (!haystack.includes(q)) return false;
            }
            return true;
        });

        histCountBadge.textContent = `${filtered.length} ${filtered.length === 1 ? "record" : "records"}`;

        if (filtered.length === 0) {
            historyTableContainer.innerHTML = `
                <div class="empty-state">
                    ${state.borrowings.length === 0
                        ? "No book borrowings recorded for your school yet. Use the \"Issue & Return\" tab to issue a resource to a student."
                        : "No borrowing records match your current search or filter."}
                </div>
            `;
            return;
        }

        historyTableContainer.innerHTML = `
            <div class="table-responsive">
                <table class="data-table">
                    <thead>
                        <tr>
                            <th>Resource</th>
                            <th>Student</th>
                            <th>Issue / Due Date</th>
                            <th>Return / Condition</th>
                            <th>Fine (UGX)</th>
                            <th>Status</th>
                            <th>Action</th>
                        </tr>
                    </thead>
                    <tbody>
                        ${filtered.map((b) => {
                            const canReturn = b.status !== "RETURNED";
                            const res = state.resourceMap.get(b.resourceId);
                            const fineVal = Number(b.fineAmount || 0);
                            return `
                                <tr>
                                    <td>
                                        <strong>${escapeHtml(resourceLabel(b.resourceId))}</strong>
                                        ${res ? `<div style="margin-top:2px;">${resourceTypeBadge(res.resourceType)}</div>` : ""}
                                    </td>
                                    <td>${escapeHtml(studentLabel(b.studentId))}</td>
                                    <td style="font-size:0.85rem;">
                                        <div>Issued: <strong>${escapeHtml(b.issueDate || "-")}</strong></div>
                                        <div>Due: <strong>${escapeHtml(b.dueDate || "-")}</strong></div>
                                    </td>
                                    <td style="font-size:0.85rem;">
                                        ${b.returnDate
                                            ? `<div>${escapeHtml(b.returnDate)}</div><div style="color:var(--text-muted);">${escapeHtml(b.returnCondition || "Good")}</div>`
                                            : `<span style="color:var(--text-muted);">Not returned</span>`}
                                    </td>
                                    <td>
                                        <strong style="color:${fineVal > 0 ? "var(--star-red-600)" : "inherit"};">${escapeHtml(formatUgx(fineVal))}</strong>
                                    </td>
                                    <td>${borrowingStatusBadge(b)}</td>
                                    <td>
                                        ${canReturn
                                            ? `<button type="button" class="btn btn-success btn-sm lib-quick-return-btn" data-borrowing-id="${escapeHtml(b.id)}">↩️ Return</button>`
                                            : `<span style="color:var(--text-muted);font-size:0.82rem;">Closed</span>`}
                                    </td>
                                </tr>
                            `;
                        }).join("")}
                    </tbody>
                </table>
            </div>
        `;

        historyTableContainer.querySelectorAll(".lib-quick-return-btn").forEach((btn) => {
            btn.addEventListener("click", () => {
                const borrowingId = btn.dataset.borrowingId;
                activateTab("circulation");
                renderReturnLoanSelector(borrowingId);
                returnDateInput.focus();
            });
        });
    }

    async function refreshLibraryData() {
        const [catsRes, resourcesRes] = await Promise.all([
            apiRequest("/library/categories"),
            apiRequest("/library/resources")
        ]);

        state.categories = catsRes.data || [];
        state.categoryMap.clear();
        state.categories.forEach((c) => state.categoryMap.set(c.id, c));

        state.resources = resourcesRes.data || [];
        state.resourceMap.clear();
        state.resources.forEach((r) => state.resourceMap.set(r.id, r));

        try {
            const borrowRes = await apiRequest("/library/borrowings");
            state.borrowings = borrowRes.data || [];
            state.canManageBorrowings = true;
        } catch (err) {
            state.borrowings = [];
            state.canManageBorrowings = false;
            if (err.status !== 403) throw err;
        }

        state.borrowingMap.clear();
        state.borrowings.forEach((b) => state.borrowingMap.set(b.id, b));

        renderKpis();
        renderCategoryDropdownsAndTable();
        renderCatalogTable();
        renderIssueResourceSelector();
        renderReturnLoanSelector();
        renderBorrowingHistoryTable();
    }

    async function bootstrapData() {
        showBanner("", "");
        refreshBtn.disabled = true;
        refreshBtn.textContent = "⏳ Loading...";
        try {
            const studentsRes = await apiRequest("/students?status=ACTIVE&size=100");
            state.students = studentsRes.data?.items || [];
            state.studentMap.clear();
            state.students.forEach((s) => state.studentMap.set(s.id, s));

            issueStudentSelect.innerHTML = state.students.length === 0
                ? `<option value="">No active students registered yet</option>`
                : state.students.map((s) => `
                    <option value="${escapeHtml(s.id)}">${escapeHtml(s.admissionNumber)} — ${escapeHtml(s.firstName)} ${escapeHtml(s.lastName)}</option>
                `).join("");

            await refreshLibraryData();
        } catch (err) {
            showBanner("error", `Failed to load library data: ${err.message}`);
            catalogTableContainer.innerHTML = `<div class="empty-state">Unable to load school library catalog.</div>`;
            historyTableContainer.innerHTML = `<div class="empty-state">Unable to load borrowing history.</div>`;
        } finally {
            refreshBtn.disabled = false;
            refreshBtn.textContent = "🔄 Refresh All";
        }
    }

    resTypeSelect.addEventListener("change", () => syncDigitalHint());

    resForm.addEventListener("submit", async (e) => {
        e.preventDefault();
        const title = (resTitleInput.value || "").trim();
        const totalCopies = Number(resCopiesInput.value);
        const pubYearRaw = (resYearInput.value || "").trim();
        const publicationYear = pubYearRaw ? Number(pubYearRaw) : null;

        if (!title) {
            showBanner("error", "Resource title is required.");
            return;
        }
        if (!Number.isInteger(totalCopies) || totalCopies < 1) {
            showBanner("error", "Total copies must be a whole number of at least 1.");
            return;
        }
        if (publicationYear !== null && (!Number.isInteger(publicationYear) || publicationYear < 1400 || publicationYear > 2100)) {
            showBanner("error", "Publication year must be a valid 4-digit year (1400–2100).");
            return;
        }

        resSubmitBtn.disabled = true;
        resSubmitBtn.textContent = "⏳ Saving Resource...";
        try {
            const res = await apiRequest("/library/resources", {
                method: "POST",
                body: JSON.stringify({
                    categoryId: resCategorySelect.value || null,
                    title,
                    author: (resAuthorInput.value || "").trim() || null,
                    isbn: (resIsbnInput.value || "").trim() || null,
                    publisher: (resPublisherInput.value || "").trim() || null,
                    publicationYear,
                    description: (resDescInput.value || "").trim() || null,
                    resourceType: resTypeSelect.value || "PHYSICAL_BOOK",
                    shelfLocation: (resShelfInput.value || "").trim() || null,
                    totalCopies
                })
            });
            const created = res.data;
            resForm.reset();
            resCopiesInput.value = "1";
            syncDigitalHint();
            showBanner("success", `"${created.title}" (${getResourceTypeMeta(created.resourceType).label}, ${created.totalCopies} cop${created.totalCopies === 1 ? "y" : "ies"}) added to your school library.`);
            showToast(`Added "${created.title}" to catalog!`, "success");
            await refreshLibraryData();
        } catch (err) {
            showBanner("error", `Failed to add library resource: ${err.message}`);
            showToast(err.message, "error");
        } finally {
            resSubmitBtn.disabled = false;
            resSubmitBtn.textContent = "💾 Save Library Resource";
        }
    });

    catForm.addEventListener("submit", async (e) => {
        e.preventDefault();
        const categoryNameVal = (newCatNameInput.value || "").trim();
        if (!categoryNameVal) {
            showBanner("error", "Category name is required.");
            return;
        }

        catSubmitBtn.disabled = true;
        catSubmitBtn.textContent = "⏳ Creating...";
        try {
            const res = await apiRequest("/library/categories", {
                method: "POST",
                body: JSON.stringify({
                    categoryName: categoryNameVal,
                    description: (newCatDescInput.value || "").trim() || null
                })
            });
            catForm.reset();
            showBanner("success", `Library category "${res.data.categoryName}" created.`);
            showToast("Category created!", "success");
            await refreshLibraryData();
            resCategorySelect.value = res.data.id;
        } catch (err) {
            showBanner("error", `Failed to create category: ${err.message}`);
            showToast(err.message, "error");
        } finally {
            catSubmitBtn.disabled = false;
            catSubmitBtn.textContent = "➕ Create Category";
        }
    });

    issueForm.addEventListener("submit", async (e) => {
        e.preventDefault();
        const resourceId = issueResourceSelect.value;
        const studentId = issueStudentSelect.value;
        const issueDate = issueDateInput.value || todayIsoDate();
        const dueDate = issueDueInput.value;

        if (!resourceId) {
            showBanner("error", "Please select an available library resource to issue.");
            return;
        }
        if (!studentId) {
            showBanner("error", "Please select an eligible active student.");
            return;
        }
        if (!dueDate) {
            showBanner("error", "Due date is required.");
            return;
        }
        if (dueDate < issueDate) {
            showBanner("error", "Due date cannot be earlier than the issue date.");
            return;
        }

        issueSubmitBtn.disabled = true;
        issueSubmitBtn.textContent = "⏳ Issuing...";
        try {
            const res = await apiRequest("/library/borrowings/issue", {
                method: "POST",
                body: JSON.stringify({
                    resourceId,
                    studentId,
                    issueDate,
                    dueDate,
                    notes: (issueNotesInput.value || "").trim() || null
                })
            });
            const loan = res.data;
            issueNotesInput.value = "";
            showBanner("success", `Issued "${resourceLabel(loan.resourceId)}" to ${studentLabel(loan.studentId)} (Due ${loan.dueDate}).`);
            showToast("Book issued successfully!", "success");
            await refreshLibraryData();
            renderReturnLoanSelector(loan.id);
        } catch (err) {
            showBanner("error", `Failed to issue resource: ${err.message}`);
            showToast(err.message, "error");
        } finally {
            issueSubmitBtn.disabled = false;
            issueSubmitBtn.textContent = "📤 Issue to Student";
        }
    });

    returnBorrowingSelect.addEventListener("change", () => syncSelectedReturnLoanNote());
    returnDateInput.addEventListener("change", () => syncSelectedReturnLoanNote());

    returnForm.addEventListener("submit", async (e) => {
        e.preventDefault();
        const borrowingId = returnBorrowingSelect.value;
        if (!borrowingId) {
            showBanner("error", "Please select an active borrowing record to return.");
            return;
        }
        const fineRaw = (returnFineInput.value || "").trim();
        let fineAmount = null;
        if (fineRaw !== "") {
            fineAmount = Number(fineRaw);
            if (!Number.isFinite(fineAmount) || fineAmount < 0) {
                showBanner("error", "Fine override must be UGX 0 or greater.");
                return;
            }
        }

        returnSubmitBtn.disabled = true;
        returnSubmitBtn.textContent = "⏳ Recording Return...";
        try {
            const res = await apiRequest(`/library/borrowings/${encodeURIComponent(borrowingId)}/return`, {
                method: "POST",
                body: JSON.stringify({
                    returnDate: returnDateInput.value || null,
                    returnCondition: returnConditionSelect.value || "Good",
                    fineAmount,
                    notes: (returnNotesInput.value || "").trim() || null
                })
            });
            const updated = res.data;
            returnFineInput.value = "";
            returnNotesInput.value = "";
            const fineMsg = Number(updated.fineAmount || 0) > 0
                ? ` Overdue fine recorded: ${formatUgx(updated.fineAmount)}.`
                : " No overdue fine.";
            showBanner("success", `Returned "${resourceLabel(updated.resourceId)}" from ${studentLabel(updated.studentId)} on ${updated.returnDate}.${fineMsg}`);
            showToast("Book return recorded!", "success");
            await refreshLibraryData();
        } catch (err) {
            showBanner("error", `Failed to record return: ${err.message}`);
            showToast(err.message, "error");
        } finally {
            returnSubmitBtn.disabled = false;
            returnSubmitBtn.textContent = "✅ Record Return";
        }
    });

    root.querySelectorAll("[data-lib-tab]").forEach((btn) => {
        btn.addEventListener("click", () => activateTab(btn.dataset.libTab));
    });

    catSearchInput.addEventListener("input", () => renderCatalogTable());
    catFilterCategory.addEventListener("change", () => renderCatalogTable());
    catFilterType.addEventListener("change", () => renderCatalogTable());
    catFilterAvail.addEventListener("change", () => renderCatalogTable());

    histSearchInput.addEventListener("input", () => renderBorrowingHistoryTable());
    histFilterStatus.addEventListener("change", () => renderBorrowingHistoryTable());

    refreshBtn.addEventListener("click", () => bootstrapData());

    syncDigitalHint();
    bootstrapData();
}
