import { apiRequest } from "../core/apiClient.js";
import { authStore } from "../core/authStore.js";
import { escapeHtml } from "./modal.js";
import { showToast } from "./toast.js";

/**
 * Floating "Feedback / Suggest Update" button + quick modal available on EVERY
 * authenticated dashboard screen. Auto-captures the current view/route in
 * `pageUrlOrScreen` and submits directly to POST /api/v1/feedback.
 */
const QUICK_CATEGORIES = [
    { value: "SUGGESTION", label: "💡 Suggestion" },
    { value: "FEATURE_REQUEST", label: "🚀 Feature Request" },
    { value: "BUG", label: "🐞 Bug Report" },
    { value: "COMPLAINT", label: "⚠️ Complaint" },
    { value: "PRAISE", label: "🌟 Praise" },
    { value: "OTHER", label: "💬 Other" }
];

const QUICK_EMOJIS = [
    { score: 1, emoji: "😞", title: "1/5 Poor" },
    { score: 2, emoji: "😕", title: "2/5 Fair" },
    { score: 3, emoji: "😐", title: "3/5 Good" },
    { score: 4, emoji: "😊", title: "4/5 Very Good" },
    { score: 5, emoji: "🤩", title: "5/5 Excellent" }
];

export function mountFloatingFeedbackWidget(activeRoute = "") {
    if (document.getElementById("star-floating-fb-btn")) {
        const btn = document.getElementById("star-floating-fb-btn");
        btn.dataset.routeContext = activeRoute || window.location.hash || "dashboard";
        return;
    }

    const btn = document.createElement("button");
    btn.type = "button";
    btn.id = "star-floating-fb-btn";
    btn.dataset.routeContext = activeRoute || window.location.hash || "dashboard";
    btn.title = "Send Feedback or Suggest an Update to Super Admin";
    btn.innerHTML = `<span aria-hidden="true">💬</span><span>Feedback</span>`;
    btn.style.cssText = [
        "position:fixed",
        "right:20px",
        "bottom:20px",
        "z-index:920",
        "display:inline-flex",
        "align-items:center",
        "gap:7px",
        "padding:10px 16px",
        "border-radius:999px",
        "border:1px solid rgba(255,255,255,0.45)",
        "background:linear-gradient(135deg,#0d47a1 0%,#041d4d 100%)",
        "color:#ffffff",
        "font-weight:700",
        "font-size:0.86rem",
        "box-shadow:0 8px 22px rgba(4,29,77,0.32)",
        "cursor:pointer"
    ].join(";");

    btn.addEventListener("click", () => openQuickFeedbackModal(btn.dataset.routeContext));
    document.body.appendChild(btn);
}

export function unmountFloatingFeedbackWidget() {
    document.getElementById("star-floating-fb-btn")?.remove();
    document.getElementById("star-floating-fb-backdrop")?.remove();
}

function openQuickFeedbackModal(routeContext) {
    document.getElementById("star-floating-fb-backdrop")?.remove();

    const screenLabel = String(routeContext || window.location.hash || "dashboard").replace(/^#/, "");
    let selectedCategory = "SUGGESTION";
    let selectedRating = 5;

    const backdrop = document.createElement("div");
    backdrop.id = "star-floating-fb-backdrop";
    backdrop.style.cssText = [
        "position:fixed",
        "inset:0",
        "z-index:980",
        "background:rgba(4,29,77,0.58)",
        "display:flex",
        "align-items:center",
        "justify-content:center",
        "padding:16px"
    ].join(";");

    backdrop.innerHTML = `
        <div role="dialog" aria-modal="true" aria-label="Feedback / Suggest Update" style="width:100%;max-width:480px;background:#fff;border-radius:16px;overflow:hidden;box-shadow:0 20px 50px rgba(4,29,77,0.35);">
            <div style="display:flex;justify-content:space-between;align-items:center;padding:14px 18px;background:linear-gradient(135deg,#0d47a1,#041d4d);color:#fff;">
                <div>
                    <div style="font-weight:800;font-size:1rem;">💬 Feedback / Suggest Update</div>
                    <div style="font-size:0.75rem;opacity:0.85;">Screen: ${escapeHtml(screenLabel)} • Sent privately to Super Admin</div>
                </div>
                <button type="button" id="qfb-close" aria-label="Close" style="background:none;border:none;color:#fff;font-size:1.25rem;cursor:pointer;">✕</button>
            </div>
            <form id="qfb-form" style="padding:18px;display:flex;flex-direction:column;gap:12px;">
                <div id="qfb-alert" style="display:none;padding:9px 12px;border-radius:8px;font-size:0.84rem;font-weight:600;"></div>

                <div>
                    <div style="font-size:0.8rem;font-weight:700;color:#041d4d;margin-bottom:6px;">How is your experience?</div>
                    <div style="display:flex;gap:8px;align-items:center;">
                        ${QUICK_EMOJIS.map((item) => `
                            <button type="button" class="qfb-emoji-btn" data-score="${item.score}" title="${item.title}"
                                style="flex:1;padding:7px 4px;border-radius:10px;border:2px solid ${item.score === 5 ? "#0d47a1" : "#e2e8f0"};background:${item.score === 5 ? "#eff6ff" : "#f8fafc"};font-size:1.35rem;cursor:pointer;">${item.emoji}</button>
                        `).join("")}
                    </div>
                </div>

                <div>
                    <div style="font-size:0.8rem;font-weight:700;color:#041d4d;margin-bottom:6px;">Category</div>
                    <div style="display:flex;flex-wrap:wrap;gap:6px;">
                        ${QUICK_CATEGORIES.map((c) => `
                            <button type="button" class="qfb-cat-btn" data-cat="${c.value}"
                                style="padding:5px 10px;border-radius:999px;font-size:0.78rem;font-weight:700;cursor:pointer;border:1px solid ${c.value === "SUGGESTION" ? "#0d47a1" : "#cbd5e1"};background:${c.value === "SUGGESTION" ? "#0d47a1" : "#f8fafc"};color:${c.value === "SUGGESTION" ? "#fff" : "#334155"};">${escapeHtml(c.label)}</button>
                        `).join("")}
                    </div>
                </div>

                <div>
                    <label for="qfb-subject" style="display:block;font-size:0.8rem;font-weight:700;color:#041d4d;margin-bottom:4px;">Subject</label>
                    <input id="qfb-subject" class="form-control" maxlength="200" required placeholder="Short summary (e.g. Export Excel button)">
                </div>

                <div>
                    <label for="qfb-message" style="display:block;font-size:0.8rem;font-weight:700;color:#041d4d;margin-bottom:4px;">Message</label>
                    <textarea id="qfb-message" class="form-control" rows="4" maxlength="4000" required placeholder="Describe what happened or what update you suggest..."></textarea>
                </div>

                <div style="display:flex;justify-content:flex-end;gap:8px;padding-top:4px;">
                    <button type="button" id="qfb-cancel" class="btn btn-ghost btn-sm">Cancel</button>
                    <button type="submit" id="qfb-submit" class="btn btn-primary btn-sm">📤 Send to Super Admin</button>
                </div>
            </form>
        </div>
    `;

    document.body.appendChild(backdrop);

    const close = () => backdrop.remove();
    backdrop.addEventListener("click", (e) => {
        if (e.target === backdrop) close();
    });
    backdrop.querySelector("#qfb-close").addEventListener("click", close);
    backdrop.querySelector("#qfb-cancel").addEventListener("click", close);

    const alertBox = backdrop.querySelector("#qfb-alert");
    const showAlert = (bg, color, text) => {
        alertBox.style.display = "block";
        alertBox.style.background = bg;
        alertBox.style.color = color;
        alertBox.textContent = text;
    };

    backdrop.querySelectorAll(".qfb-emoji-btn").forEach((b) => {
        b.addEventListener("click", () => {
            selectedRating = Number(b.dataset.score);
            backdrop.querySelectorAll(".qfb-emoji-btn").forEach((el) => {
                const active = Number(el.dataset.score) === selectedRating;
                el.style.borderColor = active ? "#0d47a1" : "#e2e8f0";
                el.style.background = active ? "#eff6ff" : "#f8fafc";
            });
        });
    });

    backdrop.querySelectorAll(".qfb-cat-btn").forEach((b) => {
        b.addEventListener("click", () => {
            selectedCategory = b.dataset.cat;
            backdrop.querySelectorAll(".qfb-cat-btn").forEach((el) => {
                const active = el.dataset.cat === selectedCategory;
                el.style.borderColor = active ? "#0d47a1" : "#cbd5e1";
                el.style.background = active ? "#0d47a1" : "#f8fafc";
                el.style.color = active ? "#fff" : "#334155";
            });
        });
    });

    backdrop.querySelector("#qfb-form").addEventListener("submit", async (e) => {
        e.preventDefault();
        if (authStore.isDemoMode()) {
            showAlert("#fef3c7", "#92400e", "Preview mode: sign in with a live account to send feedback to the Super Admin.");
            return;
        }
        const subject = backdrop.querySelector("#qfb-subject").value.trim();
        const message = backdrop.querySelector("#qfb-message").value.trim();
        if (!subject || !message) {
            showAlert("#fee2e2", "#991b1b", "Please enter both a subject and message.");
            return;
        }
        const submitBtn = backdrop.querySelector("#qfb-submit");
        submitBtn.disabled = true;
        submitBtn.textContent = "⏳ Sending...";
        try {
            const res = await apiRequest("/feedback", {
                method: "POST",
                body: JSON.stringify({
                    category: selectedCategory,
                    rating: selectedRating,
                    subject,
                    message,
                    sourceClient: "WEB",
                    pageUrlOrScreen: screenLabel
                })
            });
            showToast(`Feedback sent (${res?.data?.referenceNumber || "ok"})! Thank you.`, "success");
            close();
        } catch (err) {
            showAlert("#fee2e2", "#991b1b", err.message || "Could not send feedback right now.");
            submitBtn.disabled = false;
            submitBtn.textContent = "📤 Send to Super Admin";
        }
    });
}
