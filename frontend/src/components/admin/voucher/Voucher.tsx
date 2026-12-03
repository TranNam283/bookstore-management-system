import { useMemo, useState } from "react";
import { Link } from "react-router-dom";
import axios from "axios";
import useSWR from "swr";
import toast from "react-hot-toast";
import Swal from "sweetalert2";
import PageHeader from "../ui/PageHeader";
import KpiStrip from "../ui/KpiStrip";
import Badge from "../ui/Badge";
import Pagination from "../Pagination";
import SortableTh from "../SortableTh";
import AdvancedSearchPanel from "../AdvancedSearchPanel";
import InputSearch from "../InputSearch";
import Loading from "../../Loading";
import useAdvancedSearch, { useAdvancedSearchState } from "../../../hooks/admin/useAdvancedSearch";
import useAdminRole from "../../../hooks/admin/useAdminRole";
import { adminAuthHeader } from "../../../utils/adminAuth";
import type { SearchField, Voucher as VoucherType, VoucherUsage } from "../../../types/type";
import { ORDER_STATUS, formatDate, formatDateTime, formatMoney, formatNumber } from "../../../utils/format";
import { ORDER_STATUS_TONE, PROMO_STATE, describeDiscount } from "../../../utils/labels";

const API = `${import.meta.env.VITE_BACKEND_URL}/api/voucher`;
const fetcher = (url: string) => axios.get(url).then((r) => r.data);

type FormState = {
  id?: string;
  code: string;
  name: string;
  description: string;
  discountType: "PERCENT" | "FIXED";
  discountValue: string;
  maxDiscount: string;
  minOrderValue: string;
  usageLimit: string;
  perUserLimit: string;
  startAt: string;
  endAt: string;
  status: number;
};

const toInputDate = (v?: string | null) => (v ? v.slice(0, 16) : "");

const emptyForm = (): FormState => {
  const now = new Date();
  const pad = (n: number) => String(n).padStart(2, "0");
  const end = new Date(now.getTime() + 30 * 86400000);
  return {
    code: "",
    name: "",
    description: "",
    discountType: "FIXED",
    discountValue: "",
    maxDiscount: "",
    minOrderValue: "0",
    usageLimit: "100",
    perUserLimit: "1",
    startAt: `${now.getFullYear()}-${pad(now.getMonth() + 1)}-${pad(now.getDate())}T00:00`,
    endAt: `${end.getFullYear()}-${pad(end.getMonth() + 1)}-${pad(end.getDate())}T23:59`,
    status: 1,
  };
};

const fromVoucher = (v: VoucherType): FormState => ({
  id: v.id,
  code: v.code,
  name: v.name,
  description: v.description ?? "",
  discountType: v.discountType,
  discountValue: String(v.discountValue),
  maxDiscount: v.maxDiscount ? String(v.maxDiscount) : "",
  minOrderValue: String(v.minOrderValue ?? 0),
  usageLimit: String(v.usageLimit),
  perUserLimit: String(v.perUserLimit),
  startAt: toInputDate(v.startAt),
  endAt: toInputDate(v.endAt),
  status: v.status,
});

/** Voucher (mã giảm giá cho hóa đơn): danh sách (main) + chi tiết, lịch sử dùng mã / form (sub). */
function Voucher() {
  const { isAdmin } = useAdminRole();
  const { request, groups, applyGroups, sortBy, sortDir, toggleSort, page, limit } =
    useAdvancedSearchState(20);
  const { items, total, totalPages, summary, isLoading, mutate } =
    useAdvancedSearch<VoucherType>("/api/voucher/search", request);
  const [selectedId, setSelectedId] = useState<string | null>(null);
  const [mode, setMode] = useState<"detail" | "form">("detail");
  const [form, setForm] = useState<FormState>(emptyForm());

  const selected = items.find((v) => v.id === selectedId) ?? (mode === "detail" ? items[0] : undefined);

  const fields: SearchField[] = useMemo(
    () => [
      { key: "discountValue", label: "Mức giảm", type: "number" },
      { key: "minOrderValue", label: "Đơn tối thiểu", type: "number" },
      { key: "usedCount", label: "Số lượt đã dùng", type: "number" },
      { key: "remaining", label: "Số lượt còn lại", type: "number" },
      { key: "totalDiscount", label: "Tổng tiền đã giảm", type: "number" },
      { key: "startAt", label: "Ngày bắt đầu", type: "date" },
      { key: "endAt", label: "Ngày kết thúc", type: "date" },
      {
        key: "state",
        label: "Trạng thái",
        type: "select",
        options: Object.entries(PROMO_STATE).map(([value, v]) => ({ value, label: v.label })),
      },
      {
        key: "discountType",
        label: "Hình thức",
        type: "select",
        options: [
          { value: "PERCENT", label: "Giảm theo %" },
          { value: "FIXED", label: "Giảm số tiền" },
        ],
      },
      { key: "code", label: "Mã voucher", type: "text" },
    ],
    [],
  );

  const th = (field: string, label: string, className = "") => (
    <SortableTh field={field} label={label} sortBy={sortBy} sortDir={sortDir} onSort={toggleSort} className={className} />
  );

  return (
    <div className="bg-[#f1f4f9] min-h-full">
      <PageHeader
        title={`Voucher – mã giảm giá (${formatNumber(total)})`}
        breadcrumb={[{ label: "Khuyến mãi" }, { label: "Voucher" }]}
        subtitle="Khách nhập mã ở trang thanh toán để giảm trên cả hóa đơn. Mỗi mã có đơn tối thiểu, tổng số lượt, số lần mỗi khách được dùng và thời hạn; hóa đơn bị hủy sẽ được hoàn lượt."
        actions={
          <>
            <InputSearch />
            {isAdmin && (
              <button
                type="button"
                onClick={() => {
                  setForm(emptyForm());
                  setMode("form");
                }}
                className="rounded bg-[#C62028] px-3 py-[6px] text-[13px] font-medium text-white hover:bg-[#a81b22]"
              >
                + Tạo voucher
              </button>
            )}
          </>
        }
      />
      <div className="p-2 space-y-2">
        <KpiStrip
          items={[
            { label: "Tổng voucher", value: formatNumber(summary.count), strong: true },
            { label: "Đang dùng được", value: formatNumber(summary.running) },
            { label: "Lượt đã dùng", value: formatNumber(summary.usedCount) },
            { label: "Tổng tiền đã giảm cho khách", value: formatMoney(summary.totalDiscount), strong: true },
          ]}
        />
        <AdvancedSearchPanel fields={fields} value={groups} onApply={applyGroups} />

        <div className="grid grid-cols-1 xl:grid-cols-[minmax(0,1fr)_420px] gap-2">
          <div className="bg-white border border-gray-300 rounded">
            <div className="overflow-auto max-h-[calc(100vh-300px)]">
              <table className="admin-table">
                <thead>
                  <tr>
                    {th("code", "Mã")}
                    {th("name", "Tên voucher")}
                    {th("discountValue", "Mức giảm")}
                    {th("minOrderValue", "Đơn tối thiểu", "num")}
                    {th("usedCount", "Đã dùng / tổng", "num")}
                    {th("endAt", "Thời hạn")}
                    <th>Trạng thái</th>
                    {th("totalDiscount", "Tiền đã giảm", "num")}
                  </tr>
                </thead>
                <tbody>
                  {isLoading && items.length === 0 ? (
                    <tr>
                      <td colSpan={8}>
                        <Loading height={60} size={40} color="black" thickness={2} />
                      </td>
                    </tr>
                  ) : items.length ? (
                    items.map((v) => (
                      <tr
                        key={v.id}
                        onClick={() => {
                          setSelectedId(v.id);
                          setMode("detail");
                        }}
                        className={`cursor-pointer ${mode === "detail" && selected?.id === v.id ? "is-selected" : ""}`}
                      >
                        <td className="font-semibold tracking-wide">{v.code}</td>
                        <td className="wrap min-w-[130px]">{v.name}</td>
                        <td>{describeDiscount(v.discountType, v.discountValue, v.maxDiscount)}</td>
                        <td className="num">{formatNumber(v.minOrderValue)}</td>
                        <td className="num">
                          {formatNumber(v.usedCount)} / {formatNumber(v.usageLimit)}
                        </td>
                        <td>
                          {formatDate(v.startAt)} – {formatDate(v.endAt)}
                        </td>
                        <td>
                          <Badge tone={PROMO_STATE[v.state]?.tone}>{PROMO_STATE[v.state]?.label}</Badge>
                        </td>
                        <td className="num font-semibold">{formatNumber(v.totalDiscount)}</td>
                      </tr>
                    ))
                  ) : (
                    <tr>
                      <td colSpan={8} className="py-6 text-center text-gray-500">
                        Không có voucher phù hợp
                      </td>
                    </tr>
                  )}
                </tbody>
                {items.length > 0 && (
                  <tfoot>
                    <tr>
                      <td colSpan={4}>Tổng {formatNumber(summary.count)} voucher (theo bộ lọc)</td>
                      <td className="num">{formatNumber(summary.usedCount)}</td>
                      <td colSpan={2}></td>
                      <td className="num">{formatNumber(summary.totalDiscount)}</td>
                    </tr>
                  </tfoot>
                )}
              </table>
            </div>
            <Pagination totalPages={totalPages} currentPage={page} limit={limit} totalItems={total} />
          </div>

          <aside className="bg-white border border-gray-300 rounded self-start xl:sticky xl:top-[60px]">
            {mode === "form" ? (
              <VoucherForm
                form={form}
                setForm={setForm}
                onCancel={() => setMode("detail")}
                onSaved={(id) => {
                  mutate();
                  setSelectedId(id);
                  setMode("detail");
                }}
              />
            ) : selected ? (
              <VoucherDetailPanel
                voucher={selected}
                canEdit={isAdmin}
                onEdit={() => {
                  setForm(fromVoucher(selected));
                  setMode("form");
                }}
                onChanged={() => mutate()}
              />
            ) : (
              <p className="py-8 text-center text-gray-500">Chọn một voucher để xem chi tiết</p>
            )}
          </aside>
        </div>
      </div>
    </div>
  );
}

function VoucherDetailPanel({
  voucher,
  canEdit,
  onEdit,
  onChanged,
}: {
  voucher: VoucherType;
  canEdit: boolean;
  onEdit: () => void;
  onChanged: () => void;
}) {
  const { data, mutate } = useSWR<{ voucher: VoucherType; usages: VoucherUsage[] }>(
    `${API}/${voucher.id}`,
    fetcher,
    { revalidateOnFocus: false },
  );
  const v = data?.voucher ?? voucher;
  const usedPercent = v.usageLimit ? Math.min(100, (v.usedCount / v.usageLimit) * 100) : 0;

  const toggleStatus = async () => {
    try {
      await axios.patch(`${API}/${v.id}/status`, { status: v.status === 1 ? 0 : 1 }, { headers: adminAuthHeader() });
      toast.success(v.status === 1 ? "Đã tạm dừng voucher" : "Đã bật lại voucher");
      mutate();
      onChanged();
    } catch (err: any) {
      toast.error(err?.response?.data?.message || "Cập nhật thất bại");
    }
  };

  const remove = async () => {
    const result = await Swal.fire({
      title: `Xóa voucher ${v.code}?`,
      text: "Chỉ xóa được voucher chưa có khách sử dụng.",
      icon: "warning",
      showCancelButton: true,
      confirmButtonText: "Xóa",
      cancelButtonText: "Hủy",
    });
    if (!result.isConfirmed) return;
    try {
      await axios.delete(`${API}/${v.id}`, { headers: adminAuthHeader() });
      toast.success("Đã xóa voucher");
      onChanged();
    } catch (err: any) {
      toast.error(err?.response?.data?.message || "Xóa thất bại");
    }
  };

  return (
    <div className="space-y-3 p-3 text-[13px]">
      <div className="flex items-start justify-between gap-2">
        <div>
          <div className="inline-block rounded border border-dashed border-[#C62028] px-2 py-[1px] font-mono text-[15px] font-bold tracking-wider text-[#C62028]">
            {v.code}
          </div>
          <div className="mt-1 font-semibold text-gray-900">{v.name}</div>
          {v.description && <div className="text-gray-600">{v.description}</div>}
        </div>
        <Badge tone={PROMO_STATE[v.state]?.tone}>{PROMO_STATE[v.state]?.label}</Badge>
      </div>

      <dl className="grid grid-cols-[120px_minmax(0,1fr)] gap-x-2 gap-y-0.5 rounded border border-gray-200 px-2 py-1.5 text-[12.5px]">
        <dt className="text-gray-500">Mức giảm</dt>
        <dd className="font-semibold">{describeDiscount(v.discountType, v.discountValue, v.maxDiscount)}</dd>
        <dt className="text-gray-500">Đơn tối thiểu</dt>
        <dd>{formatMoney(v.minOrderValue)}</dd>
        <dt className="text-gray-500">Mỗi khách dùng</dt>
        <dd>tối đa {v.perUserLimit} lần</dd>
        <dt className="text-gray-500">Thời hạn</dt>
        <dd>
          {formatDateTime(v.startAt)} → {formatDateTime(v.endAt)}
        </dd>
        <dt className="text-gray-500">Người tạo</dt>
        <dd>{v.createdByName ?? "-"}</dd>
      </dl>

      <div>
        <div className="mb-0.5 flex justify-between text-[12px] text-gray-600">
          <span>
            Đã dùng <b className="text-gray-900">{formatNumber(v.usedCount)}</b> / {formatNumber(v.usageLimit)} lượt
          </span>
          <span>Còn {formatNumber(v.remaining)} lượt</span>
        </div>
        <div className="h-2 rounded bg-gray-100" title={`${usedPercent.toFixed(0)}%`}>
          <div className="h-2 rounded bg-[#257de0]" style={{ width: `${usedPercent}%` }} />
        </div>
        <div className="mt-1 text-[12px] text-gray-600">
          Tổng tiền đã giảm cho khách: <b className="text-gray-900">{formatMoney(v.totalDiscount)}</b>
        </div>
      </div>

      {canEdit && (
        <div className="flex flex-wrap gap-2">
          <button type="button" onClick={onEdit} className="rounded bg-[#C62028] px-3 py-[5px] text-white hover:bg-[#a81b22]">
            Sửa
          </button>
          {v.state !== "ENDED" && (
            <button type="button" onClick={toggleStatus} className="rounded border border-gray-300 px-3 py-[5px] hover:bg-gray-50">
              {v.status === 1 ? "Tạm dừng" : "Bật lại"}
            </button>
          )}
          <button type="button" onClick={remove} className="ml-auto rounded border border-red-300 px-3 py-[5px] text-red-700 hover:bg-red-50">
            Xóa
          </button>
        </div>
      )}

      <div>
        <div className="mb-1 font-semibold text-gray-700">Lịch sử dùng mã ({data?.usages.length ?? 0})</div>
        {!data ? (
          <Loading height={40} size={30} color="black" thickness={2} />
        ) : data.usages.length ? (
          <div className="max-h-[360px] overflow-auto">
            <table className="admin-table">
              <thead>
                <tr>
                  <th>Hóa đơn</th>
                  <th>Ngày dùng</th>
                  <th>Trạng thái</th>
                  <th className="num">Giảm</th>
                </tr>
              </thead>
              <tbody>
                {data.usages.map((u) => (
                  <tr key={u.id}>
                    <td>
                      <Link to={`/admin/orders?selected=${u.orderId}&q=${u.orderCode}`} className="font-semibold text-blue-700 hover:underline">
                        {u.orderCode}
                      </Link>
                      <div className="text-[11px] text-gray-500">{u.customerName}</div>
                    </td>
                    <td>{formatDateTime(u.usedAt)}</td>
                    <td>
                      <Badge tone={ORDER_STATUS_TONE[u.orderStatus]}>{ORDER_STATUS[u.orderStatus]}</Badge>
                    </td>
                    <td className="num">{formatNumber(u.discountAmount)}</td>
                  </tr>
                ))}
              </tbody>
            </table>
          </div>
        ) : (
          <p className="py-4 text-center text-[12px] text-gray-500">Chưa có khách nào dùng mã này</p>
        )}
      </div>
    </div>
  );
}

function VoucherForm({
  form,
  setForm,
  onCancel,
  onSaved,
}: {
  form: FormState;
  setForm: React.Dispatch<React.SetStateAction<FormState>>;
  onCancel: () => void;
  onSaved: (id: string) => void;
}) {
  const [saving, setSaving] = useState(false);
  const set = <K extends keyof FormState>(key: K, value: FormState[K]) => setForm((f) => ({ ...f, [key]: value }));

  const submit = async (e: React.FormEvent) => {
    e.preventDefault();
    setSaving(true);
    const payload = {
      code: form.code,
      name: form.name,
      description: form.description,
      discountType: form.discountType,
      discountValue: Number(form.discountValue),
      maxDiscount: form.discountType === "PERCENT" && form.maxDiscount ? Number(form.maxDiscount) : null,
      minOrderValue: Number(form.minOrderValue || 0),
      usageLimit: Number(form.usageLimit),
      perUserLimit: Number(form.perUserLimit),
      startAt: form.startAt,
      endAt: form.endAt,
      status: form.status,
    };
    try {
      const res = form.id
        ? await axios.put(`${API}/${form.id}`, payload, { headers: adminAuthHeader() })
        : await axios.post(API, payload, { headers: adminAuthHeader() });
      toast.success(form.id ? "Đã cập nhật voucher" : "Đã tạo voucher");
      onSaved(res.data.id);
    } catch (err: any) {
      toast.error(err?.response?.data?.message || "Lưu thất bại");
    } finally {
      setSaving(false);
    }
  };

  const input = "w-full border border-gray-300 rounded px-2 py-[5px] text-[13px] outline-none focus:border-blue-500";
  const label = "flex flex-col gap-0.5 text-[12px] text-gray-600";

  return (
    <form onSubmit={submit} className="space-y-2 p-3 text-[13px]">
      <div className="flex items-center justify-between">
        <b>{form.id ? `Sửa voucher ${form.code}` : "Tạo voucher"}</b>
        <button type="button" onClick={onCancel} className="text-[12px] text-gray-600 hover:underline">
          Đóng
        </button>
      </div>
      <div className="grid grid-cols-2 gap-2">
        <label className={label}>
          Mã voucher *
          <input className={`${input} font-mono uppercase`} value={form.code} onChange={(e) => set("code", e.target.value.toUpperCase())} required maxLength={30} placeholder="SALE50K" />
        </label>
        <label className={label}>
          Trạng thái
          <select className={input} value={form.status} onChange={(e) => set("status", Number(e.target.value))}>
            <option value={1}>Bật</option>
            <option value={0}>Tạm dừng</option>
          </select>
        </label>
        <label className={`${label} col-span-2`}>
          Tên voucher *
          <input className={input} value={form.name} onChange={(e) => set("name", e.target.value)} required maxLength={150} />
        </label>
        <label className={`${label} col-span-2`}>
          Mô tả
          <input className={input} value={form.description} onChange={(e) => set("description", e.target.value)} maxLength={500} />
        </label>
        <label className={label}>
          Hình thức giảm
          <select className={input} value={form.discountType} onChange={(e) => set("discountType", e.target.value as FormState["discountType"])}>
            <option value="FIXED">Giảm số tiền</option>
            <option value="PERCENT">Giảm theo % giá trị đơn</option>
          </select>
        </label>
        <label className={label}>
          {form.discountType === "PERCENT" ? "Phần trăm giảm (%) *" : "Số tiền giảm (đ) *"}
          <input className={input} type="number" min={1} max={form.discountType === "PERCENT" ? 100 : undefined} value={form.discountValue} onChange={(e) => set("discountValue", e.target.value)} required />
        </label>
        {form.discountType === "PERCENT" && (
          <label className={label}>
            Giảm tối đa (đ)
            <input className={input} type="number" min={0} value={form.maxDiscount} onChange={(e) => set("maxDiscount", e.target.value)} />
          </label>
        )}
        <label className={label}>
          Giá trị đơn tối thiểu (đ)
          <input className={input} type="number" min={0} value={form.minOrderValue} onChange={(e) => set("minOrderValue", e.target.value)} />
        </label>
        <label className={label}>
          Tổng số lượt *
          <input className={input} type="number" min={1} value={form.usageLimit} onChange={(e) => set("usageLimit", e.target.value)} required />
        </label>
        <label className={label}>
          Mỗi khách dùng tối đa *
          <input className={input} type="number" min={1} value={form.perUserLimit} onChange={(e) => set("perUserLimit", e.target.value)} required />
        </label>
        <label className={label}>
          Bắt đầu *
          <input className={input} type="datetime-local" value={form.startAt} onChange={(e) => set("startAt", e.target.value)} required />
        </label>
        <label className={label}>
          Kết thúc *
          <input className={input} type="datetime-local" value={form.endAt} onChange={(e) => set("endAt", e.target.value)} required />
        </label>
      </div>
      <div className="flex gap-2 pt-1">
        <button type="submit" disabled={saving} className="rounded bg-[#C62028] px-4 py-[6px] font-medium text-white hover:bg-[#a81b22] disabled:opacity-60">
          {saving ? "Đang lưu..." : form.id ? "Lưu thay đổi" : "Tạo voucher"}
        </button>
        <button type="button" onClick={onCancel} className="rounded border border-gray-300 px-3 py-[6px]">
          Hủy
        </button>
      </div>
    </form>
  );
}

export default Voucher;
