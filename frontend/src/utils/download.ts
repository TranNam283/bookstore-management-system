import axios from "axios";
import { adminAuthHeader } from "./adminAuth";

type Options = {
  method?: "get" | "post";
  body?: unknown;
  /** true: mở file trong tab mới (xem / in PDF); false: tải file về máy */
  open?: boolean;
};

/** Lấy tên file từ header Content-Disposition (hỗ trợ filename*=UTF-8''...). */
const fileNameOf = (header: string | undefined, fallback: string) => {
  if (!header) return fallback;
  const utf8 = /filename\*=UTF-8''([^;]+)/i.exec(header);
  if (utf8) return decodeURIComponent(utf8[1]);
  const plain = /filename="?([^";]+)"?/i.exec(header);
  return plain ? plain[1] : fallback;
};

/**
 * Tải file báo cáo (Excel / PDF) từ backend kèm token đăng nhập. Với PDF có thể mở ở tab mới để xem
 * và in (tab được mở ngay khi bấm để không bị trình duyệt chặn popup).
 */
export async function downloadReport(path: string, options: Options = {}) {
  const win = options.open ? window.open("", "_blank") : null;
  try {
    const res = await axios.request({
      url: `${import.meta.env.VITE_BACKEND_URL}${path}`,
      method: options.method ?? "get",
      data: options.body,
      responseType: "blob",
      headers: adminAuthHeader(),
    });
    const blob = new Blob([res.data], { type: res.headers["content-type"] });
    const url = URL.createObjectURL(blob);
    if (win) {
      win.location.href = url;
    } else {
      const a = document.createElement("a");
      a.href = url;
      a.download = fileNameOf(res.headers["content-disposition"], "bao-cao");
      document.body.appendChild(a);
      a.click();
      a.remove();
    }
    setTimeout(() => URL.revokeObjectURL(url), 60_000);
  } catch (err) {
    win?.close();
    throw err;
  }
}
