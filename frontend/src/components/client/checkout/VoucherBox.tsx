import { useState } from "react";
import axios from "axios";
import useSWR from "swr";
import type { Voucher } from "../../../types/type";
import { describeDiscount } from "../../../utils/labels";
import { formatDate } from "../../../utils/format";

const fetcher = (url: string) => axios.get(url).then((r) => r.data);

type Props = {
  userId?: string;
  appliedCode: string | null;
  applying: boolean;
  error?: string | null;
  onApply: (code: string) => void;
  onRemove: () => void;
};

/** Ô nhập mã giảm giá + danh sách voucher khách đang dùng được (trang thanh toán). */
function VoucherBox({ userId, appliedCode, applying, error, onApply, onRemove }: Props) {
  const [code, setCode] = useState("");
  const { data: vouchers = [] } = useSWR<Voucher[]>(
    `${import.meta.env.VITE_BACKEND_URL}/api/voucher/available${userId ? `?userId=${userId}` : ""}`,
    fetcher,
    { revalidateOnFocus: false },
  );

  return (
    <div className="space-y-2 rounded-md border border-gray-300 p-3">
      <h5 className="font-semibold">Mã giảm giá</h5>
      {appliedCode ? (
        <div className="flex items-center justify-between rounded border border-dashed border-[#C62028] bg-red-50 px-3 py-2">
          <span>
            Đã áp dụng mã <b className="font-mono tracking-wide text-[#C62028]">{appliedCode}</b>
          </span>
          <button type="button" onClick={onRemove} className="text-[0.85rem] text-gray-600 hover:underline">
            Bỏ mã
          </button>
        </div>
      ) : (
        <div className="flex gap-2">
          <input
            value={code}
            onChange={(e) => setCode(e.target.value.toUpperCase())}
            onKeyDown={(e) => {
              if (e.key === "Enter") {
                e.preventDefault();
                if (code.trim()) onApply(code.trim());
              }
            }}
            placeholder="Nhập mã, ví dụ XMAS2026"
            className="flex-1 rounded border border-gray-300 px-3 py-2 font-mono uppercase outline-none focus:border-gray-500"
          />
          <button
            type="button"
            disabled={!code.trim() || applying}
            onClick={() => onApply(code.trim())}
            className="rounded bg-[#C62028] px-4 py-2 text-[0.9rem] font-medium text-white disabled:opacity-50"
          >
            {applying ? "Đang kiểm tra..." : "Áp dụng"}
          </button>
        </div>
      )}
      {error && <p className="text-[0.85rem] text-red-600">{error}</p>}

      {!appliedCode && vouchers.length > 0 && (
        <div className="space-y-1">
          <p className="text-[0.85rem] text-gray-600">Mã bạn có thể dùng:</p>
          {vouchers.map((v) => (
            <button
              key={v.id}
              type="button"
              onClick={() => onApply(v.code)}
              className="flex w-full items-center justify-between gap-2 rounded border border-gray-200 px-3 py-1.5 text-left text-[0.85rem] hover:border-[#C62028]"
            >
              <span>
                <b className="font-mono text-[#C62028]">{v.code}</b> – {v.name}
                <span className="block text-gray-500">
                  Giảm {describeDiscount(v.discountType, v.discountValue, v.maxDiscount)}
                  {v.minOrderValue > 0 && ` cho đơn từ ${v.minOrderValue.toLocaleString("vi-VN")}đ`} · HSD {formatDate(v.endAt)}
                </span>
              </span>
              <span className="shrink-0 text-[#C62028]">Dùng</span>
            </button>
          ))}
        </div>
      )}
    </div>
  );
}

export default VoucherBox;
