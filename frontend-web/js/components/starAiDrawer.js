import { apiRequest } from "../core/apiClient.js";
import { authStore } from "../core/authStore.js";
import { escapeHtml } from "./modal.js";

/**
 * Interactive "Ask STAR AI" slide-over drawer backed by POST /api/v1/ai/chat.
 * Never holds or sends any Gemini API key in the browser.
 * Includes role-tailored starter prompts, session/local chat history, safe
 * markdown rendering, and a clear offline indicator.
 */
const ROLE_STARTERS = {
    SUPER_ADMIN: [
        "How do I review new user feedback?",
        "How does Flutterwave subaccount routing work?",
        "Explain subscription tiers and renewal checks"
    ],
    SCHOOL_ADMIN: [
        "How do I generate student report card PDFs?",
        "How do I link a parent account to a student?",
        "Tips for organizing Term 1 fee invoices"
    ],
    TEACHER: [
        "How do I take class attendance quickly?",
        "How are CA and Exam marks weighted?",
        "Suggest 3 quick classroom revision strategies"
    ],
    STUDENT: [
        "Where do I download my report card PDF?",
        "How can I check my fee balance and receipts?",
        "Share a study timetable tip for exams"
    ],
    PARENT: [
        "How do I pay school fees with Mobile Money?",
        "Where do I view my child's attendance and marks?",
        "How can I contact the school or send feedback?"
    ],
    ACCOUNTANT: [
        "How do I track overdue student invoices?",
        "How do payment receipts work in UGX?"
    ]
};

function storageKey() {
    const uid = authStore.getUser()?.id || "anon";
    return `star_ai_history_v1_${uid}`;
}

function loadHistory() {
    try {
        const raw = sessionStorage.getItem(storageKey()) || localStorage.getItem(storageKey());
        const parsed = raw ? JSON.parse(raw) : [];
        return Array.isArray(parsed) ? parsed.slice(-20) : [];
    } catch {
        return [];
    }
}

function saveHistory(history) {
    try {
        sessionStorage.setItem(storageKey(), JSON.stringify(history.slice(-20)));
    } catch {
        // Ignore storage quota errors
    }
}

function renderSafeMarkdown(text) {
    // Strictly escape HTML FIRST so model/user text can never inject script or markup
    let safe = escapeHtml(text || "");
    safe = safe.replace(/\*\*(.+?)\*\*/g, "<strong>$1</strong>");
    safe = safe.replace(/`([^`]+)`/g, `<code style="background:#e2e8f0;padding:1px 5px;border-radius:4px;font-size:0.84em;">$1</code>`);
    safe = safe.replace(/\n- /g, "\n• ");
    safe = safe.replace(/\n/g, "<br>");
    return safe;
}

export function mountStarAiWidget() {
    if (document.getElementById("star-ai-fab")) {
        return;
    }

    const btn = document.createElement("button");
    btn.type = "button";
    btn.id = "star-ai-fab";
    btn.title = "Ask STAR AI Assistant";
    btn.innerHTML = `<span aria-hidden="true">✨</span><span>Ask STAR AI</span>`;
    btn.style.cssText = [
        "position:fixed",
        "right:20px",
        "bottom:68px",
        "z-index:920",
        "display:inline-flex",
        "align-items:center",
        "gap:7px",
        "padding:10px 16px",
        "border-radius:999px",
        "border:1px solid rgba(255,255,255,0.45)",
        "background:linear-gradient(135deg,#d32f2f 0%,#9b1c1c 100%)",
        "color:#ffffff",
        "font-weight:700",
        "font-size:0.86rem",
        "box-shadow:0 8px 22px rgba(155,28,28,0.34)",
        "cursor:pointer"
    ].join(";");

    btn.addEventListener("click", openStarAiDrawer);
    document.body.appendChild(btn);
}

export function unmountStarAiWidget() {
    document.getElementById("star-ai-fab")?.remove();
    document.getElementById("star-ai-drawer-backdrop")?.remove();
}

function openStarAiDrawer() {
    document.getElementById("star-ai-drawer-backdrop")?.remove();

    const role = authStore.getPrimaryRole();
    const starters = ROLE_STARTERS[role] || ROLE_STARTERS.STUDENT;
    let history = loadHistory();

    const backdrop = document.createElement("div");
    backdrop.id = "star-ai-drawer-backdrop";
    backdrop.style.cssText = [
        "position:fixed",
        "inset:0",
        "z-index:985",
        "background:rgba(4,29,77,0.45)",
        "display:flex",
        "justify-content:flex-end"
    ].join(";");

    backdrop.innerHTML = `
        <aside role="dialog" aria-modal="true" aria-label="Ask STAR AI"
            style="width:100%;max-width:420px;height:100%;background:#ffffff;display:flex;flex-direction:column;box-shadow:-12px 0 36px rgba(4,29,77,0.28);">
            <div style="padding:14px 16px;background:linear-gradient(135deg,#041d4d,#0d47a1);color:#fff;display:flex;align-items:center;justify-content:space-between;">
                <div>
                    <div style="font-weight:800;font-size:1rem;">✨ Ask STAR AI</div>
                    <div style="font-size:0.74rem;opacity:0.85;">Powered by Gemini • Tailored for ${escapeHtml(role.replace(/_/g, " "))}</div>
                </div>
                <div style="display:flex;gap:8px;align-items:center;">
                    <button type="button" id="ai-clear-btn" title="Clear conversation" style="background:rgba(255,255,255,0.16);border:none;color:#fff;border-radius:8px;padding:4px 8px;font-size:0.74rem;cursor:pointer;">Clear</button>
                    <button type="button" id="ai-close-btn" aria-label="Close" style="background:none;border:none;color:#fff;font-size:1.25rem;cursor:pointer;">✕</button>
                </div>
            </div>

            <div id="ai-offline-bar" style="display:${navigator.onLine ? "none" : "block"};background:#fef3c7;color:#92400e;padding:8px 14px;font-size:0.8rem;font-weight:700;border-bottom:1px solid #fcd34d;">
                ⚠️ You are offline. Ask STAR AI requires an internet connection.
            </div>

            <div id="ai-messages" style="flex:1;overflow-y:auto;padding:14px;display:flex;flex-direction:column;gap:10px;background:#f8fafc;"></div>

            <div id="ai-starters" style="padding:8px 12px;border-top:1px solid #e2e8f0;display:flex;flex-wrap:wrap;gap:6px;background:#fff;">
                ${starters.map((s) => `
                    <button type="button" class="ai-starter-chip" data-prompt="${escapeHtml(s)}"
                        style="border:1px solid #cbd5e1;background:#eff6ff;color:#0d47a1;border-radius:999px;padding:4px 10px;font-size:0.75rem;font-weight:700;cursor:pointer;text-align:left;">${escapeHtml(s)}</button>
                `).join("")}
            </div>

            <form id="ai-chat-form" style="padding:10px 12px;border-top:1px solid #e2e8f0;display:flex;gap:8px;background:#fff;">
                <input id="ai-chat-input" class="form-control" maxlength="2000" placeholder="Ask about attendance, fees, grading..." autocomplete="off">
                <button type="submit" id="ai-send-btn" class="btn btn-primary btn-sm">Send</button>
            </form>
        </aside>
    `;

    document.body.appendChild(backdrop);

    const msgBox = backdrop.querySelector("#ai-messages");
    const offlineBar = backdrop.querySelector("#ai-offline-bar");
    const input = backdrop.querySelector("#ai-chat-input");
    const sendBtn = backdrop.querySelector("#ai-send-btn");

    const onNetChange = () => {
        offlineBar.style.display = navigator.onLine ? "none" : "block";
    };
    window.addEventListener("online", onNetChange);
    window.addEventListener("offline", onNetChange);

    const close = () => {
        window.removeEventListener("online", onNetChange);
        window.removeEventListener("offline", onNetChange);
        backdrop.remove();
    };

    backdrop.addEventListener("click", (e) => {
        if (e.target === backdrop) close();
    });
    backdrop.querySelector("#ai-close-btn").addEventListener("click", close);

    function renderMessages(thinking = false) {
        if (history.length === 0 && !thinking) {
            msgBox.innerHTML = `
                <div style="text-align:center;color:#64748b;font-size:0.86rem;padding:28px 14px;">
                    <div style="font-size:2rem;margin-bottom:8px;">✨</div>
                    <strong>Hi! I'm STAR AI.</strong><br>
                    Ask me how to use any STAR PLATFORM feature or tap a starter prompt below.
                </div>
            `;
            return;
        }
        msgBox.innerHTML = history.map((m) => {
            const isUser = m.role === "user";
            return `
                <div style="align-self:${isUser ? "flex-end" : "flex-start"};max-width:88%;padding:9px 12px;border-radius:12px;font-size:0.86rem;line-height:1.45;${isUser
                    ? "background:#0d47a1;color:#fff;border-bottom-right-radius:4px;"
                    : "background:#fff;color:#0f172a;border:1px solid #e2e8f0;border-bottom-left-radius:4px;"}">
                    ${renderSafeMarkdown(m.content)}
                </div>
            `;
        }).join("") + (thinking
            ? `<div style="align-self:flex-start;padding:8px 12px;border-radius:12px;background:#fff;border:1px solid #e2e8f0;font-size:0.82rem;color:#64748b;">Thinking...</div>`
            : "");
        msgBox.scrollTop = msgBox.scrollHeight;
    }

    async function sendPrompt(text) {
        const prompt = (text || "").trim();
        if (!prompt) return;

        if (!navigator.onLine) {
            history.push({ role: "user", content: prompt });
            history.push({ role: "assistant", content: "You appear to be offline. Reconnect to the internet to chat with STAR AI." });
            saveHistory(history);
            renderMessages(false);
            return;
        }

        if (authStore.isDemoMode()) {
            history.push({ role: "user", content: prompt });
            history.push({ role: "assistant", content: "Preview Mode: sign in with a live account connected to the Spring Boot backend to use Gemini AI." });
            saveHistory(history);
            renderMessages(false);
            return;
        }

        const priorHistory = history.slice(-12);
        history.push({ role: "user", content: prompt });
        saveHistory(history);
        input.value = "";
        sendBtn.disabled = true;
        renderMessages(true);

        try {
            const res = await apiRequest("/ai/chat", {
                method: "POST",
                body: JSON.stringify({
                    message: prompt,
                    history: priorHistory
                })
            });
            const reply = res?.data?.reply || "I could not generate a response right now. Please try again.";
            history.push({ role: "assistant", content: reply });
        } catch (err) {
            history.push({
                role: "assistant",
                content: err?.offline
                    ? "You are offline. STAR AI requires a live internet connection and was not queued."
                    : (err.message || "STAR AI is temporarily unavailable.")
            });
        } finally {
            saveHistory(history);
            sendBtn.disabled = false;
            renderMessages(false);
        }
    }

    backdrop.querySelector("#ai-clear-btn").addEventListener("click", () => {
        history = [];
        saveHistory(history);
        renderMessages(false);
    });

    backdrop.querySelectorAll(".ai-starter-chip").forEach((chip) => {
        chip.addEventListener("click", () => sendPrompt(chip.dataset.prompt));
    });

    backdrop.querySelector("#ai-chat-form").addEventListener("submit", (e) => {
        e.preventDefault();
        sendPrompt(input.value);
    });

    renderMessages(false);
    input.focus();
}
