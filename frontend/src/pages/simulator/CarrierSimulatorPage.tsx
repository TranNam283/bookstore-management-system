import axios from "axios";
import { useMemo, useState } from "react";
import useSWR from "swr";
import toast from "react-hot-toast";
import Swal from "sweetalert2";
import type { Shipment } from "../../types/type";
import { formatDateTime } from "../../utils/format";
import { SHIPMENT_STATUS, TONE_CLASS } from "../../utils/labels";

const API = import.meta.env.VITE_BACKEND_URL;

const fetcher = (url: string) => axios.get(url).then((res) => res.data);

const TABS: { key: string; label: string; statuses: string[] | null }[] = [
  { key: "pick", label: "Chờ lấy hàng", statuses: ["READY_TO_PICK"] },
  { key: "moving", label: "Đang vận chuyển", statuses: ["PICKED_UP", "DELIVERING"] },
  { key: "done", label: "Đã giao", statuses: ["DELIVERED"] },
  { key: "failed", label: "Giao thất bại", statuses: ["FAILED"] },
  { key: "all", label: "Tất cả", statuses: null },
];

// nút báo trạng thái của ĐVVC (mỗi lần bấm = một webhook có chữ ký gửi về cửa hàng)
const ACTIONS: Record<string, { label: string; className: string; location: string }> = {
  PICKED_UP: {
    label: "Đã lấy hàng",
    className: "bg-blue-600 text-white hover:bg-blue-700",
    location: "Kho cửa hàng",
  },
  DELIVERING: {
    label: "Cập nhật: đang giao",
    className: "border border-indigo-400 bg-white text-indigo-700 hover:bg-indigo-50",
    location: "Bưu cục phát",
  },
  DELIVERED: {
    label: "Giao thành công",
    className: "bg-emerald-600 text-white hover:bg-emerald-700",
    location: "",
  },
  FAILED: {
    label: "Giao thất bại",
    className: "border border-red-400 bg-white text-red-700 hover:bg-red-50",
    location: "",
  },
};

const FAIL_REASONS = [
  "Khách không nghe máy 3 lần",
  "Khách từ chối nhận hàng",
  "Sai địa chỉ, không liên lạc được người nhận",
];

/**
 * Trang GIẢ LẬP đơn vị vận chuyển (bên thứ 3, kiểu GHN / GHTK). Cửa hàng không tự chuyển "Đang
 * giao" / "Giao thành công": shipper thao tác trên hệ thống của ĐVVC, ĐVVC gửi webhook có chữ ký
 * HMAC về cửa hàng (POST /api/shipping/webhook) và hóa đơn tự cập nhật.
 */
function CarrierSimulatorPage() {
  const [tab, setTab] = useState("pick");
  const [q, setQ] = useState("");
  const [busy, setBusy] = useState<string | null>(null);
  const { data, isLoading, error, mutate } = useSWR<Shipment[]>(`${API}/api/carrier-sim/shipments`, fetcher, {
    refreshInterval: 15_000,
  });

  const shipments = useMemo(() => data ?? [], [data]);
  const current = TABS.find((t) => t.key === tab) ?? TABS[0];
  const keyword = q.trim().toLowerCase();
  const rows = shipments.filter(
    (s) =>
      (!current.statuses || current.statuses.includes(s.status)) &&
      (!keyword ||
        [s.trackingCode, s.orderCode, s.receiverName, s.receiverPhone].some((v) =>
          (v ?? "").toLowerCase().includes(keyword),
        )),
  );
  const countOf = (statuses: string[] | null) =>
    statuses ? shipments.filter((s) => statuses.includes(s.status)).length : shipments.length;

  const report = async (shipment: Shipment, status: string) => {
    let note: string | undefined;
    if (status === "FAILED") {
      const res = await Swal.fire({
        title: `Giao thất bại ${shipment.trackingCode}?`,
        input: "select",
        inputOptions: Object.fromEntries(FAIL_REASONS.map((r) => [r, r])),
        showCancelButton: true,
        confirmButtonText: "Báo giao thất bại",
        cancelButtonText: "Thôi",
        confirmButtonColor: "#b91c1c",
      });
      if (!res.isConfirmed) return;
      note = res.value as string;
    }
    setBusy(shipment.trackingCode);
    try {
      await axios.post(`${API}/api/carrier-sim/shipments/${shipment.trackingCode}/events`, {
        status,
        note,
        location: ACTIONS[status].location || shipment.address?.split(", ").slice(-2).join(", "),
      });
      toast.success(`Đã báo "${ACTIONS[status].label}" cho cửa hàng (webhook)`);
      await mutate();
    } catch (err: any) {
      toast.error(err?.response?.data?.message || "Gửi webhook thất bại");
    } finally {
      setBusy(null);
    }
  };

  return (
    <div className="min-h-screen bg-[#f3f6f4] text-[14px] text-[#1f2937]">
      <header className="bg-[#00804a] text-white">
        <div className="mx-auto flex max-w-[1200px] flex-wrap items-center justify-between gap-2 px-4 py-3">
          <div>
            <div className="text-[18px] font-bold">🚚 Đơn vị vận chuyển – Cổng đối tác (giả lập)</div>
            <div className="text-[12px] opacity-85">
              Đóng vai hệ thống của đơn vị giao hàng (bên thứ 3). Mỗi nút bấm = ĐVVC gửi webhook có chữ ký HMAC về
              cửa hàng.
            </div>
          </div>
          <button
            type="button"
            onClick={() => mutate()}
            className="rounded border border-white/40 px-3 py-1 text-[13px] hover:bg-white/10"
          >
            ↻ Tải lại
          </button>
        </div>
      </header>

      <main className="mx-auto max-w-[1200px] space-y-3 px-4 py-4">
        <div className="flex flex-wrap items-center gap-2">
          {TABS.map((t) => (
            <button
              key={t.key}
              type="button"
              onClick={() => setTab(t.key)}
              className={`rounded border px-3 py-1 ${
                tab === t.key ? "border-[#00804a] bg-[#00804a] text-white" : "border-gray-300 bg-white hover:bg-gray-50"
              }`}
            >
              {t.label} <b>{countOf(t.statuses)}</b>
            </button>
          ))}
          <input
            value={q}
            onChange={(e) => setQ(e.target.value)}
            placeholder="Tìm mã vận đơn, mã đơn, người nhận, SĐT"
            className="ml-auto w-[300px] rounded border border-gray-300 px-2 py-1 outline-none focus:border-[#00804a]"
          />
        </div>

        <div className="overflow-auto rounded border border-gray-300 bg-white">
          <table className="w-full border-collapse">
            <thead className="bg-gray-50 text-left text-[13px] text-gray-600">
              <tr>
                <th className="px-3 py-2">Mã vận đơn</th>
                <th className="px-3 py-2">Đơn hàng</th>
                <th className="px-3 py-2">Người nhận / địa chỉ</th>
                <th className="px-3 py-2 text-right">Thu hộ (COD)</th>
                <th className="px-3 py-2">Trạng thái</th>
                <th className="px-3 py-2">Hành trình gần nhất</th>
                <th className="px-3 py-2">Báo trạng thái</th>
              </tr>
            </thead>
            <tbody>
              {error ? (
                <tr>
                  <td colSpan={7} className="px-3 py-6 text-center text-red-600">
                    {error?.response?.data?.message || "Không tải được danh sách vận đơn"}
                  </td>
                </tr>
              ) : isLoading ? (
                <tr>
                  <td colSpan={7} className="px-3 py-6 text-center text-gray-500">
                    Đang tải...
                  </td>
                </tr>
              ) : rows.length === 0 ? (
                <tr>
                  <td colSpan={7} className="px-3 py-6 text-center text-gray-500">
                    Không có vận đơn. Cửa hàng tạo vận đơn ở trang quản trị: Hóa đơn → đơn “Đã xác nhận” → “Tạo vận đơn”.
                  </td>
                </tr>
              ) : (
                rows.map((s) => {
                  const last = s.events[s.events.length - 1];
                  return (
                    <tr key={s.trackingCode} className="border-t border-gray-200 align-top">
                      <td className="px-3 py-2 font-semibold">
                        {s.trackingCode}
                        <div className="text-[12px] font-normal text-gray-500">{formatDateTime(s.createdAt)}</div>
                      </td>
                      <td className="px-3 py-2">
                        #{s.orderCode}
                        <div className="text-[12px] text-gray-500">
                          {s.totalQuantity} cuốn · {s.paymethod?.toUpperCase()}
                        </div>
                      </td>
                      <td className="max-w-[260px] px-3 py-2">
                        {s.receiverName} – {s.receiverPhone}
                        <div className="text-[12px] text-gray-500">{s.address}</div>
                      </td>
                      <td className="px-3 py-2 text-right font-semibold">
                        {s.codAmount > 0 ? `${s.codAmount.toLocaleString("vi-VN")}đ` : "0đ"}
                      </td>
                      <td className="px-3 py-2">
                        <span className={`font-semibold ${TONE_CLASS[SHIPMENT_STATUS[s.status]?.tone ?? "gray"]}`}>
                          {s.statusLabel}
                        </span>
                      </td>
                      <td className="max-w-[240px] px-3 py-2 text-[12.5px] text-gray-600">
                        {last ? (
                          <>
                            {formatDateTime(last.createdAt)} – {last.description}
                            {last.location ? ` (${last.location})` : ""}
                          </>
                        ) : (
                          "-"
                        )}
                      </td>
                      <td className="px-3 py-2">
                        <div className="flex flex-wrap gap-1.5">
                          {s.nextStatuses.length === 0 ? (
                            <span className="text-gray-400">—</span>
                          ) : (
                            s.nextStatuses.map((next) => (
                              <button
                                key={next}
                                type="button"
                                disabled={busy !== null}
                                onClick={() => report(s, next)}
                                className={`rounded px-2.5 py-1 text-[12.5px] font-medium disabled:opacity-50 ${ACTIONS[next]?.className}`}
                              >
                                {ACTIONS[next]?.label ?? next}
                              </button>
                            ))
                          )}
                        </div>
                      </td>
                    </tr>
                  );
                })
              )}
            </tbody>
          </table>
        </div>
      </main>
    </div>
  );
}

export default CarrierSimulatorPage;
