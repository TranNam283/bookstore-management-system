import Swal from "sweetalert2";

const escapeHtml = (text: string) =>
  text.replace(/[&<>"']/g, (c) => ({ "&": "&amp;", "<": "&lt;", ">": "&gt;", '"': "&quot;", "'": "&#39;" })[c] ?? c);

/**
 * Hộp thoại chọn lý do (hủy đơn, trả hàng, từ chối trả hàng): chọn lý do có sẵn hoặc tự nhập.
 * Trả về lý do, hoặc null nếu người dùng bấm "Thôi".
 */
export async function askReason(options: {
  title: string;
  text?: string;
  reasons: string[];
  confirmText: string;
  danger?: boolean;
}): Promise<string | null> {
  const other = "__other__";
  const result = await Swal.fire({
    title: options.title,
    html: `
      ${options.text ? `<p style="margin:0 0 10px;font-size:14px;color:#555">${escapeHtml(options.text)}</p>` : ""}
      <select id="reason-select" class="swal2-select" style="width:100%;margin:0 0 8px;font-size:14px">
        ${options.reasons.map((r) => `<option value="${escapeHtml(r)}">${escapeHtml(r)}</option>`).join("")}
        <option value="${other}">Lý do khác...</option>
      </select>
      <textarea id="reason-text" class="swal2-textarea" maxlength="200"
        placeholder="Nhập lý do" style="display:none;width:100%;margin:0;font-size:14px"></textarea>`,
    didOpen: () => {
      const select = document.getElementById("reason-select") as HTMLSelectElement | null;
      const text = document.getElementById("reason-text") as HTMLTextAreaElement | null;
      select?.addEventListener("change", () => {
        if (text) text.style.display = select.value === other ? "block" : "none";
        if (select.value === other) text?.focus();
      });
    },
    preConfirm: () => {
      const select = document.getElementById("reason-select") as HTMLSelectElement | null;
      const text = document.getElementById("reason-text") as HTMLTextAreaElement | null;
      const reason = select?.value === other ? (text?.value ?? "").trim() : (select?.value ?? "");
      if (!reason) {
        Swal.showValidationMessage("Vui lòng nhập lý do");
        return false;
      }
      return reason;
    },
    icon: "question",
    showCancelButton: true,
    confirmButtonText: options.confirmText,
    cancelButtonText: "Thôi",
    confirmButtonColor: options.danger ? "#C62028" : undefined,
    focusConfirm: false,
  });
  return result.isConfirmed ? (result.value as string) : null;
}
