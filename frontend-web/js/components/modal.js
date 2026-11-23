/**
 * Reusable Shared Pop-up Dialogs (POP-001..POP-006) matching approved STAR PLATFORM mockups.
 */
export function showModal({ type = "info", title, message, confirmText = "OK", cancelText = null, onConfirm = null }) {
    const root = document.getElementById("modal-root");
    root.innerHTML = `
        <div class="modal-overlay" role="dialog" aria-modal="true" aria-labelledby="star-modal-title">
            <div class="modal-box">
                <div class="modal-header ${type}">
                    <span id="star-modal-title">${escapeHtml(title)}</span>
                    <button type="button" class="btn-close-modal" aria-label="Close"
                            style="background:none;border:none;color:#fff;font-size:1.2rem;cursor:pointer;">✕</button>
                </div>
                <div class="modal-body">
                    <p style="margin:0;line-height:1.5;">${escapeHtml(message)}</p>
                </div>
                <div class="modal-footer">
                    ${cancelText ? `<button type="button" class="btn btn-ghost btn-cancel-modal">${escapeHtml(cancelText)}</button>` : ""}
                    <button type="button" class="btn ${type === "danger" ? "btn-danger" : type === "success" ? "btn-success" : "btn-primary"} btn-confirm-modal">
                        ${escapeHtml(confirmText)}
                    </button>
                </div>
            </div>
        </div>
    `;

    const close = () => { root.innerHTML = ""; };
    root.querySelector(".btn-close-modal").addEventListener("click", close);
    root.querySelector(".btn-cancel-modal")?.addEventListener("click", close);
    root.querySelector(".btn-confirm-modal").addEventListener("click", () => {
        close();
        if (onConfirm) onConfirm();
    });
}

export function escapeHtml(str) {
    return String(str ?? "")
        .replace(/&/g, "&amp;")
        .replace(/</g, "&lt;")
        .replace(/>/g, "&gt;")
        .replace(/"/g, "&quot;")
        .replace(/'/g, "&#39;");
}
