import axios from "axios";
import { useMemo, useState } from "react";
import { Link, useNavigate, useSearchParams } from "react-router-dom";
import useSWR from "swr";
import toast from "react-hot-toast";
import useCountdown, { formatCountdown } from "../../hooks/useCountdown";

const API = import.meta.env.VITE_BACKEND_URL;

interface PaymentInfo {
  orderCode: string;
  amount: number;
  status: number;
  expiresAt?: string | null;
  receiver?: string;
  totalQuantity?: number;
}

const fetcher = (url: string) => axios.get(url).then((res) => res.data);

/** Ô vuông giống mã QR, sinh từ mã đơn (chỉ để minh họa, không quét được). */
function FakeQr({ seed }: { seed: string }) {
  const cells = useMemo(() => {
    let h = 2166136261;
    for (const ch of seed) h = Math.imul(h ^ ch.charCodeAt(0), 16777619);
    const out: boolean[] = [];
    for (let i = 0; i < 21 * 21; i++) {
      h = Math.imul(h ^ (h >>> 13), 1274126177);
      out.push(((h >>> 7) & 1) === 1);
    }
    // 3 ô định vị ở góc như mã QR thật
    const finders = [
      [0, 0],
      [0, 14],
      [14, 0],
    ];
    return out.map((on, i) => {
      const r = Math.floor(i / 21);
      const c = i % 21;
      const f = finders.find(([R, C]) => r >= R && r < R + 7 && c >= C && c < C + 7);
      if (!f) return on;
      const rr = r - f[0];
      const cc = c - f[1];
      return rr === 0 || rr === 6 || cc === 0 || cc === 6 || (rr >= 2 && rr <= 4 && cc >= 2 && cc <= 4);
    });
  }, [seed]);
  return (
    <div className="grid grid-cols-[repeat(21,1fr)] w-[210px] h-[210px] bg-white p-2 border border-gray-200">
      {cells.map((on, i) => (
        <span key={i} className={on ? "bg-[#1a1a1a]" : "bg-white"} />
      ))}
    </div>
  );
}

/**
 * Cổng thanh toán MoMo GIẢ LẬP (chạy local). Ở môi trường thử nghiệm thật, mã QR chỉ quét được
 * bằng app MoMo bản thử nghiệm và MoMo không gọi về được localhost, nên đơn đứng mãi ở "Chờ thanh
 * toán". Trang này đóng vai MoMo: bấm nút -> backend tạo kết quả có chữ ký HMAC như MoMo gửi về
 * -> đi qua đúng hàm xử lý kết quả thanh toán.
 */
function MomoSimulatorPage() {
  const [params] = useSearchParams();
  const navigate = useNavigate();
  const orderCode = params.get("orderCode") ?? "";
  const momoOrderId = params.get("orderId") ?? orderCode;
  const [sending, setSending] = useState(false);

  const { data, error, isLoading } = useSWR<PaymentInfo>(
    orderCode ? `${API}/api/payment/momo/simulator/${orderCode}` : null,
    fetcher,
    { revalidateOnFocus: false, shouldRetryOnError: false },
  );
  const secondsLeft = useCountdown(data?.status === -1 ? data?.expiresAt : null);
  const payable = data?.status === -1 && secondsLeft !== null && secondsLeft > 0;

  const send = async (result: "success" | "cancel") => {
    setSending(true);
    try {
      const res = await axios.post(`${API}/api/payment/momo/simulator/${orderCode}`, { result });
      navigate(res.data.redirectUrl, { replace: true });
    } catch (err: any) {
      toast.error(err?.response?.data?.message || "Không gửi được kết quả thanh toán");
      setSending(false);
    }
  };

  return (
    <div className="min-h-screen bg-[#f6f1f5] text-[#222]">
      <header className="bg-[#A50064] text-white">
        <div className="mx-auto flex max-w-[960px] items-center justify-between px-4 py-3">
          <div className="flex items-center gap-3">
            <span className="flex h-10 w-10 items-center justify-center rounded-lg bg-white text-[11px] font-black text-[#A50064]">
              MoMo
            </span>
            <div>
              <div className="text-[18px] font-bold leading-tight">Cổng thanh toán MoMo</div>
              <div className="text-[12px] opacity-80">Môi trường giả lập (development) – không trừ tiền thật</div>
            </div>
          </div>
          <span className="rounded bg-white/15 px-2 py-1 text-[12px] font-semibold">SIMULATOR</span>
        </div>
      </header>

      <main className="mx-auto max-w-[960px] px-4 py-8">
        {!orderCode || error ? (
          <div className="rounded-lg bg-white p-8 text-center shadow">
            <p className="font-semibold">Không tìm thấy giao dịch</p>
            <Link to="/order" className="mt-3 inline-block text-[#A50064] underline">
              Về danh sách đơn hàng
            </Link>
          </div>
        ) : isLoading || !data ? (
          <div className="rounded-lg bg-white p-8 text-center shadow">Đang tải giao dịch...</div>
        ) : (
          <div className="grid gap-6 rounded-lg bg-white p-6 shadow md:grid-cols-[1fr_300px]">
            <section className="space-y-4">
              <h1 className="text-[20px] font-bold">Thông tin đơn hàng</h1>
              <dl className="grid grid-cols-[150px_1fr] gap-y-2 text-[15px]">
                <dt className="text-gray-500">Nhà cung cấp</dt>
                <dd className="font-semibold">Bookstore</dd>
                <dt className="text-gray-500">Mã đơn hàng</dt>
                <dd className="font-semibold">{data.orderCode}</dd>
                <dt className="text-gray-500">Mã giao dịch</dt>
                <dd className="break-all text-[13px]">{momoOrderId}</dd>
                <dt className="text-gray-500">Người nhận</dt>
                <dd>
                  {data.receiver} ({data.totalQuantity} cuốn)
                </dd>
                <dt className="text-gray-500">Số tiền</dt>
                <dd className="text-[22px] font-bold text-[#A50064]">{data.amount.toLocaleString("vi-VN")}đ</dd>
                <dt className="text-gray-500">Hết hạn sau</dt>
                <dd className="font-semibold">
                  {data.status !== -1 ? "—" : secondsLeft !== null ? formatCountdown(secondsLeft) : "—"}
                </dd>
              </dl>

              {data.status !== -1 ? (
                <div className="rounded border border-amber-300 bg-amber-50 p-3 text-[14px]">
                  Đơn hàng không còn chờ thanh toán (đã thanh toán / đã hủy).{" "}
                  <Link to={`/order/${data.orderCode}`} className="text-[#A50064] underline">
                    Xem đơn hàng
                  </Link>
                </div>
              ) : !payable ? (
                <div className="rounded border border-red-300 bg-red-50 p-3 text-[14px]">
                  Giao dịch đã hết hạn. Đơn hàng sẽ được hệ thống hủy, vui lòng đặt lại.
                </div>
              ) : null}

              <div className="rounded border border-dashed border-gray-300 bg-gray-50 p-3 text-[13px] text-gray-600">
                Ở môi trường thật, khách mở app MoMo quét mã QR rồi xác nhận; MoMo gọi về server cửa hàng (IPN) và chuyển
                khách về trang kết quả. Ở chế độ giả lập, bấm nút bên dưới để mô phỏng đúng kết quả đó (kết quả có chữ ký
                HMAC-SHA256 như MoMo gửi).
              </div>

              <div className="flex flex-wrap gap-3">
                <button
                  type="button"
                  disabled={!payable || sending}
                  onClick={() => send("success")}
                  className="rounded-md bg-[#A50064] px-5 py-2.5 font-semibold text-white hover:bg-[#8a0054] disabled:opacity-40"
                >
                  Xác nhận thanh toán
                </button>
                <button
                  type="button"
                  disabled={data.status !== -1 || sending}
                  onClick={() => send("cancel")}
                  className="rounded-md border border-gray-300 bg-white px-5 py-2.5 font-semibold hover:bg-gray-50 disabled:opacity-40"
                >
                  Hủy giao dịch
                </button>
              </div>
            </section>

            <aside className="flex flex-col items-center gap-3 rounded-lg bg-[#fbeaf4] p-5">
              <div className="text-[15px] font-semibold text-[#A50064]">Quét mã để thanh toán</div>
              <FakeQr seed={momoOrderId} />
              <p className="text-center text-[12px] text-gray-600">Mã QR minh họa (giả lập) – không quét được bằng app thật</p>
            </aside>
          </div>
        )}
      </main>
    </div>
  );
}

export default MomoSimulatorPage;
