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
import useGetCategories1 from "../../../hooks/admin/useGetCategories1";
import { adminAuthHeader } from "../../../utils/adminAuth";
import type {
  AdvancedSearchRequest,
  Book,
  PromotionProgram as ProgramType,
  PromotionProgramDetail,
  SearchField,
} from "../../../types/type";
import { ORDER_STATUS, formatDate, formatDateTime, formatMoney, formatNumber } from "../../../utils/format";
import { ORDER_STATUS_TONE, PROMO_STATE } from "../../../utils/labels";
import { ProgramParts } from "./ProgramParts";
import {
  type PartKind,
  type RuleDraft,
  type VoucherDraft,
  ruleFromServer,
  rulePayload,
  voucherFromServer,
  voucherPayload,
} from "./programDrafts";
import { PROGRAM_TEMPLATES, type ProgramTemplate, buildFromTemplate, inputDate } from "./programTemplates";

const API = `${import.meta.env.VITE_BACKEND_URL}/api`;
const fetcher = (url: string) => axios.get(url).then((r) => r.data);
const errorMessage = (err: any, fallback: string) => err?.response?.data?.message || fallback;

const toInputDate = (v?: string | null) => (v ? v.slice(0, 16) : "");

/** Số phần của chương trình: SP (giảm theo sản phẩm), HĐ (giảm theo hóa đơn), voucher. */
function PartCounts({ p }: { p: ProgramType }) {
  const chip = (label: string, count: number, title: string) => (
    <span title={title} className={`whitespace-nowrap border px-1 text-[11.5px] ${count ? "border-gray-400 text-gray-800" : "border-gray-200 text-gray-300"}`}>
      {label} {count}
    </span>
  );
  return (
    <span className="flex gap-1">
      {chip("SP", p.productRuleCount, "Giảm theo sản phẩm")}
      {chip("HĐ", p.orderRuleCount, "Giảm theo hóa đơn")}
      {chip("Voucher", p.voucherCount, "Voucher")}
    </span>
  );
}

/** Chương trình khuyến mãi: danh sách (main) + chi tiết 3 phần / form tạo, sửa (sub). */
function PromotionProgram() {
  const { isAdmin } = useAdminRole();
  const { request, groups, applyGroups, sortBy, sortDir, toggleSort, page, limit } = useAdvancedSearchState(20);
  const { items, total, totalPages, summary, isLoading, isValidating, error, mutate } =
    useAdvancedSearch<ProgramType>("/api/promotion-program/search", request);
  const [selectedId, setSelectedId] = useState<string | null>(null);
  const [mode, setMode] = useState<"detail" | "create" | "edit">("detail");

  const selected = items.find((p) => p.id === selectedId) ?? (mode === "create" ? undefined : items[0]);

  const fields: SearchField[] = useMemo(
    () => [
      {
        key: "state",
        label: "Trạng thái",
        type: "select",
        options: Object.entries(PROMO_STATE)
          .filter(([k]) => k !== "SOLD_OUT")
          .map(([value, v]) => ({ value, label: v.label })),
      },
      { key: "startAt", label: "Ngày bắt đầu", type: "date" },
      { key: "endAt", label: "Ngày kết thúc", type: "date" },
      { key: "productRuleCount", label: "Số quy tắc giảm theo sản phẩm", type: "number", min: 0, step: 1 },
      { key: "orderRuleCount", label: "Số mức giảm theo hóa đơn", type: "number", min: 0, step: 1 },
      { key: "voucherCount", label: "Số voucher", type: "number", min: 0, step: 1 },
      { key: "orderCount", label: "Số đơn áp dụng", type: "number", min: 0, step: 1, unit: "đơn" },
      { key: "discountTotal", label: "Tiền đã giảm", type: "number", min: 0, unit: "đ" },
      { key: "revenue", label: "Doanh thu", type: "number", min: 0, unit: "đ" },
      { key: "code", label: "Mã chương trình", type: "text" },
      { key: "name", label: "Tên chương trình", type: "text" },
    ],
    [],
  );

  const th = (field: string, label: string, className = "") => (
    <SortableTh field={field} label={label} sortBy={sortBy} sortDir={sortDir} onSort={toggleSort} className={className} />
  );

  return (
    <div className="bg-[#f1f4f9] min-h-full">
      <PageHeader
        title="Chương trình khuyến mãi"
        subtitle="Mỗi chương trình gồm 3 phần: giảm theo sản phẩm, giảm theo hóa đơn và voucher."
        breadcrumb={[{ label: "Bán hàng" }, { label: "Khuyến mãi" }]}
        actions={
          isAdmin && (
            <button
              type="button"
              onClick={() => setMode("create")}
              className="bg-[#C62028] px-3 py-[6px] text-[13px] font-medium text-white hover:bg-[#a81b22]"
            >
              + Tạo chương trình khuyến mãi
            </button>
          )
        }
      />
      <div className="p-2 space-y-2">
        <KpiStrip
          items={[
            { label: "Tổng chương trình", value: formatNumber(summary.count), strong: true },
            { label: "Đang chạy", value: formatNumber(summary.running) },
            { label: "Sắp diễn ra", value: formatNumber(summary.upcoming) },
            {
              label: "Đã kết thúc / tạm dừng",
              value: `${formatNumber(summary.ended)} / ${formatNumber(summary.paused)}`,
            },
            { label: "Số đơn đã áp dụng", value: formatNumber(summary.orderCount) },
            { label: "Tổng tiền đã giảm cho khách", value: formatMoney(summary.discountTotal), strong: true },
          ]}
        />
        <AdvancedSearchPanel
          fields={fields}
          value={groups}
          onApply={applyGroups}
          resultCount={total}
          isLoading={isLoading || isValidating}
          hasError={!!error}
          search={<InputSearch inline placeholder="Tìm theo mã, tên chương trình" />}
        />

        {error && (
          <div role="alert" className="flex flex-wrap items-center gap-2 border border-red-200 bg-red-50 px-3 py-2 text-[13px] text-red-700">
            Không tải được kết quả tìm kiếm. Vui lòng thử lại.
            <button type="button" onClick={() => mutate()} className="font-semibold underline">
              Thử lại
            </button>
          </div>
        )}

        <div className="grid grid-cols-1 xl:grid-cols-[minmax(0,1fr)_520px] gap-2">
          <div className="bg-white border border-gray-300">
            <div className="overflow-auto max-h-[calc(100vh-300px)]">
              <table className="admin-table">
                <thead>
                  <tr>
                    {th("code", "Mã")}
                    {th("name", "Tên chương trình")}
                    <th>Gồm</th>
                    {th("startAt", "Thời gian")}
                    <th>Trạng thái</th>
                  </tr>
                </thead>
                <tbody>
                  {isLoading && items.length === 0 ? (
                    <tr>
                      <td colSpan={5}>
                        <Loading height={60} size={40} color="black" thickness={2} />
                      </td>
                    </tr>
                  ) : items.length ? (
                    items.map((p) => (
                      <tr
                        key={p.id}
                        onClick={() => {
                          setSelectedId(p.id);
                          setMode("detail");
                        }}
                        className={`cursor-pointer ${mode !== "create" && selected?.id === p.id ? "is-selected" : ""}`}
                      >
                        <td className="font-semibold">{p.code}</td>
                        <td className="wrap min-w-[150px]">{p.name}</td>
                        <td>
                          <PartCounts p={p} />
                        </td>
                        <td>
                          {formatDate(p.startAt)} – {formatDate(p.endAt)}
                        </td>
                        <td>
                          <Badge tone={PROMO_STATE[p.state]?.tone}>{PROMO_STATE[p.state]?.label}</Badge>
                        </td>
                      </tr>
                    ))
                  ) : (
                    <tr>
                      <td colSpan={5} className="py-6 text-center text-gray-500">
                        {error ? "Chưa tải được danh sách chương trình" : "Không có chương trình phù hợp"}
                      </td>
                    </tr>
                  )}
                </tbody>
                {items.length > 0 && (
                  <tfoot>
                    <tr>
                      <td colSpan={5}>Tổng {formatNumber(summary.count)} chương trình (theo bộ lọc)</td>
                    </tr>
                  </tfoot>
                )}
              </table>
            </div>
            <Pagination totalPages={totalPages} currentPage={page} limit={limit} totalItems={total} />
          </div>

          <aside className="bg-white border border-gray-300 self-start xl:sticky xl:top-[60px]">
            {mode === "create" || (mode === "edit" && selected) ? (
              <ProgramForm
                key={mode === "edit" ? selected?.id : "new"}
                program={mode === "edit" ? selected : undefined}
                existingCodes={items.map((p) => p.code)}
                onCancel={() => setMode("detail")}
                onSaved={(id) => {
                  mutate();
                  setSelectedId(id);
                  setMode("detail");
                }}
              />
            ) : selected ? (
              <ProgramDetail
                key={selected.id}
                program={selected}
                canEdit={isAdmin}
                onEdit={() => setMode("edit")}
                onChanged={() => mutate()}
              />
            ) : (
              <p className="py-8 text-center text-gray-500">Chọn một chương trình để xem chi tiết</p>
            )}
          </aside>
        </div>
      </div>
    </div>
  );
}

/** Chi tiết chương trình: thông tin, hiệu quả, 3 phần (thêm / sửa / xóa ngay), sách được giảm, hóa đơn. */
function ProgramDetail({
  program,
  canEdit,
  onEdit,
  onChanged,
}: {
  program: ProgramType;
  canEdit: boolean;
  onEdit: () => void;
  onChanged: () => void;
}) {
  const { data, mutate } = useSWR<PromotionProgramDetail>(`${API}/promotion-program/${program.id}`, fetcher, {
    revalidateOnFocus: false,
  });
  const [tab, setTab] = useState<"books" | "orders">("books");
  const [saving, setSaving] = useState(false);
  const p = data?.program ?? program;
  const productRules = (data?.productRules ?? []).map(ruleFromServer);
  const orderRules = (data?.orderRules ?? [])
    .map(ruleFromServer)
    .sort((a, b) => a.minOrderValue - b.minOrderValue);
  const vouchers = (data?.vouchers ?? []).map(voucherFromServer);
  const headers = { headers: adminAuthHeader() };

  const refresh = () => {
    mutate();
    onChanged();
  };

  const confirm = async (title: string, text: string) =>
    (
      await Swal.fire({ title, text, icon: "warning", showCancelButton: true, confirmButtonText: "Xóa", cancelButtonText: "Hủy" })
    ).isConfirmed;

  const toggleStatus = async () => {
    try {
      await axios.patch(`${API}/promotion-program/${p.id}/status`, { status: p.status === 1 ? 0 : 1 }, headers);
      toast.success(p.status === 1 ? "Đã tạm dừng chương trình" : "Đã bật lại chương trình");
      refresh();
    } catch (err: any) {
      toast.error(errorMessage(err, "Cập nhật thất bại"));
    }
  };

  const removeProgram = async () => {
    if (!(await confirm(`Xóa chương trình ${p.code}?`, "Xóa luôn các phần của chương trình. Chỉ xóa được chương trình chưa áp dụng cho hóa đơn nào."))) return;
    try {
      await axios.delete(`${API}/promotion-program/${p.id}`, headers);
      toast.success("Đã xóa chương trình");
      onChanged();
    } catch (err: any) {
      toast.error(errorMessage(err, "Xóa thất bại"));
    }
  };

  // lưu ngay từng phần lên server
  const saveRule = async (_kind: PartKind, rule: RuleDraft, index: number | null) => {
    const list = _kind === "order" ? orderRules : productRules;
    setSaving(true);
    try {
      if (index === null) {
        await axios.post(`${API}/promotion`, { ...rulePayload(rule), programId: p.id }, headers);
      } else {
        await axios.put(`${API}/promotion/${list[index].id}`, rulePayload(rule), headers);
      }
      toast.success(index === null ? "Đã thêm vào chương trình" : "Đã cập nhật");
      refresh();
      return true;
    } catch (err: any) {
      toast.error(errorMessage(err, "Lưu thất bại"));
      return false;
    } finally {
      setSaving(false);
    }
  };

  const deleteRule = async (kind: PartKind, index: number) => {
    const rule = (kind === "order" ? orderRules : productRules)[index];
    if (!(await confirm("Xóa phần giảm giá này?", "Chỉ xóa được khi chưa áp dụng cho hóa đơn nào."))) return;
    try {
      await axios.delete(`${API}/promotion/${rule.id}`, headers);
      toast.success("Đã xóa");
      refresh();
    } catch (err: any) {
      toast.error(errorMessage(err, "Xóa thất bại"));
    }
  };

  const saveVoucher = async (voucher: VoucherDraft, index: number | null) => {
    setSaving(true);
    try {
      if (index === null) {
        await axios.post(`${API}/voucher`, { ...voucherPayload(voucher), programId: p.id }, headers);
      } else {
        await axios.put(`${API}/voucher/${vouchers[index].id}`, voucherPayload(voucher), headers);
      }
      toast.success(index === null ? "Đã thêm voucher" : "Đã cập nhật voucher");
      refresh();
      return true;
    } catch (err: any) {
      toast.error(errorMessage(err, "Lưu voucher thất bại"));
      return false;
    } finally {
      setSaving(false);
    }
  };

  const deleteVoucher = async (index: number) => {
    const voucher = vouchers[index];
    if (!(await confirm(`Xóa voucher ${voucher.code}?`, "Chỉ xóa được voucher chưa có khách sử dụng."))) return;
    try {
      await axios.delete(`${API}/voucher/${voucher.id}`, headers);
      toast.success("Đã xóa voucher");
      refresh();
    } catch (err: any) {
      toast.error(errorMessage(err, "Xóa thất bại"));
    }
  };

  return (
    <div className="space-y-3 p-3 text-[13px]">
      <div className="flex items-start justify-between gap-2">
        <div>
          <div className="text-[12px] font-semibold text-gray-500">{p.code}</div>
          <div className="text-[15px] font-semibold text-gray-900">{p.name}</div>
          {p.description && <div className="text-gray-600">{p.description}</div>}
        </div>
        <Badge tone={PROMO_STATE[p.state]?.tone}>{PROMO_STATE[p.state]?.label}</Badge>
      </div>

      <dl className="grid grid-cols-[110px_minmax(0,1fr)] gap-x-2 gap-y-0.5 border border-gray-200 px-2 py-1.5 text-[12.5px]">
        <dt className="text-gray-500">Thời gian</dt>
        <dd>
          {formatDateTime(p.startAt)} → {formatDateTime(p.endAt)}
        </dd>
        <dt className="text-gray-500">Người tạo</dt>
        <dd>{p.createdByName ?? "-"}</dd>
      </dl>

      <div className="grid grid-cols-3 gap-2">
        {[
          { label: "Số đơn áp dụng", value: formatNumber(p.orderCount) },
          { label: "Tiền đã giảm", value: formatMoney(p.discountTotal) },
          { label: "Doanh thu", value: formatMoney(p.revenue) },
        ].map((k) => (
          <div key={k.label} className="border border-gray-200 px-2 py-1">
            <div className="text-[11px] uppercase text-gray-500">{k.label}</div>
            <div className="font-semibold tabular-nums">{k.value}</div>
          </div>
        ))}
      </div>

      {canEdit && (
        <div className="flex flex-wrap gap-2">
          <button type="button" onClick={onEdit} className="bg-[#C62028] px-3 py-[5px] text-white hover:bg-[#a81b22]">
            Sửa thông tin
          </button>
          {p.state !== "ENDED" && (
            <button type="button" onClick={toggleStatus} className="border border-gray-300 px-3 py-[5px] hover:bg-gray-50">
              {p.status === 1 ? "Tạm dừng" : "Bật lại"}
            </button>
          )}
          <button type="button" onClick={removeProgram} className="ml-auto border border-red-300 px-3 py-[5px] text-red-700 hover:bg-red-50">
            Xóa
          </button>
        </div>
      )}

      {!data ? (
        <Loading height={40} size={30} color="black" thickness={2} />
      ) : (
        <ProgramParts
          productRules={productRules}
          orderRules={orderRules}
          vouchers={vouchers}
          editable={canEdit}
          saving={saving}
          onSaveRule={saveRule}
          onDeleteRule={deleteRule}
          onSaveVoucher={saveVoucher}
          onDeleteVoucher={deleteVoucher}
        />
      )}

      <div className="flex border-b border-gray-200">
        {[
          { key: "books" as const, label: `Sách được giảm (${data?.books.length ?? 0})` },
          { key: "orders" as const, label: `Hóa đơn đã áp dụng (${data?.orders.length ?? 0})` },
        ].map((t) => (
          <button
            key={t.key}
            type="button"
            onClick={() => setTab(t.key)}
            className={`-mb-px border-b-2 px-2 py-1 ${tab === t.key ? "border-[#C62028] font-semibold" : "border-transparent text-gray-600"}`}
          >
            {t.label}
          </button>
        ))}
      </div>

      {!data ? null : tab === "books" ? (
        data.books.length ? (
          <div className="max-h-[320px] overflow-auto">
            <table className="admin-table">
              <thead>
                <tr>
                  <th>Sách</th>
                  <th className="num">Giá gốc</th>
                  <th className="num">Giảm KM</th>
                  <th className="num">Giá bán</th>
                </tr>
              </thead>
              <tbody>
                {data.books.map((b) => (
                  <tr key={b.id}>
                    <td className="wrap max-w-[240px]">{b.title}</td>
                    <td className="num">{formatNumber(b.price)}</td>
                    <td className="num">{formatNumber(b.promotionDiscount)}</td>
                    <td className="num font-semibold">{formatNumber(b.finalPrice)}</td>
                  </tr>
                ))}
              </tbody>
            </table>
          </div>
        ) : (
          <p className="py-3 text-center text-[12px] text-gray-500">Chương trình chưa có phần giảm theo sản phẩm</p>
        )
      ) : data.orders.length ? (
        <div className="max-h-[320px] overflow-auto">
          <table className="admin-table">
            <thead>
              <tr>
                <th>Mã HĐ</th>
                <th>Ngày</th>
                <th>Trạng thái</th>
                <th>Phần đã dùng</th>
                <th className="num">Giảm</th>
              </tr>
            </thead>
            <tbody>
              {data.orders.map((o) => (
                <tr key={o.orderId}>
                  <td>
                    <Link to={`/admin/orders?selected=${o.orderId}&q=${o.orderCode}`} className="font-semibold text-blue-700 hover:underline">
                      {o.orderCode}
                    </Link>
                    <div className="text-[11px] text-gray-500">{o.customer}</div>
                  </td>
                  <td>{formatDate(o.createdAt)}</td>
                  <td>
                    <Badge tone={ORDER_STATUS_TONE[o.status]}>{ORDER_STATUS[o.status]}</Badge>
                  </td>
                  <td className="wrap text-[12px]">{o.parts.join(", ")}</td>
                  <td className="num">{formatNumber(o.discountAmount)}</td>
                </tr>
              ))}
            </tbody>
          </table>
        </div>
      ) : (
        <p className="py-3 text-center text-[12px] text-gray-500">Chưa có hóa đơn nào áp dụng chương trình này</p>
      )}
    </div>
  );
}

/**
 * Form chương trình. Tạo mới: nhập thông tin + thêm luôn 3 phần, lưu 1 lần. Sửa: chỉ sửa thông tin
 * (các phần sửa ở chi tiết chương trình).
 */
function ProgramForm({
  program,
  existingCodes,
  onCancel,
  onSaved,
}: {
  program?: ProgramType;
  existingCodes: string[];
  onCancel: () => void;
  onSaved: (id: string) => void;
}) {
  const isEdit = !!program;
  const [form, setForm] = useState(() => ({
    code: program?.code ?? "",
    name: program?.name ?? "",
    description: program?.description ?? "",
    startAt: program ? toInputDate(program.startAt) : inputDate(0, "00:00"),
    endAt: program ? toInputDate(program.endAt) : inputDate(14, "23:59"),
    status: program?.status ?? 1,
  }));
  const [productRules, setProductRules] = useState<RuleDraft[]>([]);
  const [orderRules, setOrderRules] = useState<RuleDraft[]>([]);
  const [vouchers, setVouchers] = useState<VoucherDraft[]>([]);
  const [saving, setSaving] = useState(false);
  const [picked, setPicked] = useState<{ code: string; run: number } | null>(null);
  const set = (patch: Partial<typeof form>) => setForm((f) => ({ ...f, ...patch }));

  // dữ liệu cho mẫu: thể loại theo tên, sách bán chạy
  const { categories } = useGetCategories1();
  const bookRequest: AdvancedSearchRequest = useMemo(() => ({ groups: [], page: 1, limit: 500 }), []);
  const { items: books } = useAdvancedSearch<Book>("/api/book/admin/search", bookRequest);

  // bấm mẫu: điền sẵn thông tin + cả 3 phần (vẫn sửa được trước khi lưu)
  const applyTemplate = (t: ProgramTemplate) => {
    const filled = buildFromTemplate(t, { categories, books, existingCodes });
    setForm(filled.info);
    setProductRules(filled.productRules);
    setOrderRules(filled.orderRules);
    setVouchers(filled.vouchers);
    setPicked((p) => ({ code: t.code, run: (p?.run ?? 0) + 1 }));
  };

  // thêm / sửa / xóa phần ngay trên trình duyệt, gửi cùng lúc khi bấm Tạo chương trình
  const upsert = <T,>(list: T[], item: T, index: number | null) =>
    index === null ? [...list, item] : list.map((x, i) => (i === index ? item : x));

  const submit = async (e: React.FormEvent) => {
    e.preventDefault();
    setSaving(true);
    const info = { ...form, code: form.code.trim().toUpperCase() };
    try {
      const res = isEdit
        ? await axios.put(`${API}/promotion-program/${program.id}`, info, { headers: adminAuthHeader() })
        : await axios.post(
            `${API}/promotion-program`,
            {
              ...info,
              rules: [...productRules, ...orderRules].map(rulePayload),
              vouchers: vouchers.map(voucherPayload),
            },
            { headers: adminAuthHeader() },
          );
      toast.success(isEdit ? "Đã cập nhật chương trình" : "Đã tạo chương trình khuyến mãi");
      onSaved(res.data.id);
    } catch (err: any) {
      toast.error(errorMessage(err, "Lưu thất bại"));
    } finally {
      setSaving(false);
    }
  };

  const input = "w-full border border-gray-300 px-2 py-[5px] text-[13px] outline-none focus:border-blue-500";
  const label = "flex flex-col gap-0.5 text-[12px] text-gray-600";

  return (
    <form onSubmit={submit} className="space-y-3 p-3 text-[13px]">
      <div className="flex items-center justify-between">
        <b>{isEdit ? `Sửa chương trình ${program.code}` : "Tạo chương trình khuyến mãi"}</b>
        <button type="button" onClick={onCancel} className="text-[12px] text-gray-600 hover:underline">
          Đóng
        </button>
      </div>
      {!isEdit && (
        <div className="border border-dashed border-gray-300 bg-gray-50 p-2">
          <div className="mb-1 text-[12px] text-gray-600">
            Chọn nhanh mẫu: điền sẵn thông tin và cả 3 phần, sửa lại được trước khi lưu
          </div>
          <div className="flex flex-wrap gap-1.5">
            {PROGRAM_TEMPLATES.map((t) => (
              <button
                key={t.code}
                type="button"
                onClick={() => applyTemplate(t)}
                className={`border px-2 py-[3px] text-[12.5px] ${
                  picked?.code === t.code
                    ? "border-[#C62028] bg-red-50 font-medium text-[#C62028]"
                    : "border-gray-300 bg-white hover:border-[#C62028] hover:text-[#C62028]"
                }`}
              >
                {t.label}
              </button>
            ))}
          </div>
        </div>
      )}
      <div className="grid grid-cols-2 gap-2">
        <label className={label}>
          Mã chương trình *
          <input className={input} value={form.code} onChange={(e) => set({ code: e.target.value.toUpperCase() })} required maxLength={30} placeholder="KM-TET2027" />
        </label>
        <label className={label}>
          Trạng thái
          <select className={input} value={form.status} onChange={(e) => set({ status: Number(e.target.value) })}>
            <option value={1}>Bật</option>
            <option value={0}>Tạm dừng</option>
          </select>
        </label>
        <label className={`${label} col-span-2`}>
          Tên chương trình *
          <input className={input} value={form.name} onChange={(e) => set({ name: e.target.value })} required maxLength={150} />
        </label>
        <label className={`${label} col-span-2`}>
          Mô tả
          <input className={input} value={form.description} onChange={(e) => set({ description: e.target.value })} maxLength={500} />
        </label>
        <label className={label}>
          Bắt đầu *
          <input className={input} type="datetime-local" value={form.startAt} onChange={(e) => set({ startAt: e.target.value })} required />
        </label>
        <label className={label}>
          Kết thúc *
          <input className={input} type="datetime-local" value={form.endAt} onChange={(e) => set({ endAt: e.target.value })} required />
        </label>
      </div>

      {isEdit ? (
        <p className="text-[12px] text-gray-500">
          Thời gian và trạng thái áp dụng cho cả 3 phần của chương trình. Thêm / sửa từng phần ở màn hình chi tiết.
        </p>
      ) : (
        <ProgramParts
          key={picked?.run ?? 0}
          productRules={productRules}
          orderRules={orderRules}
          vouchers={vouchers}
          editable
          onSaveRule={(kind, rule, index) => {
            if (kind === "order") setOrderRules((l) => upsert(l, rule, index));
            else setProductRules((l) => upsert(l, rule, index));
            return true;
          }}
          onDeleteRule={(kind, index) =>
            kind === "order"
              ? setOrderRules((l) => l.filter((_, i) => i !== index))
              : setProductRules((l) => l.filter((_, i) => i !== index))
          }
          onSaveVoucher={(voucher, index) => {
            setVouchers((l) => upsert(l, voucher, index));
            return true;
          }}
          onDeleteVoucher={(index) => setVouchers((l) => l.filter((_, i) => i !== index))}
        />
      )}

      <div className="flex gap-2 border-t border-gray-200 pt-2">
        <button type="submit" disabled={saving} className="bg-[#C62028] px-4 py-[6px] font-medium text-white hover:bg-[#a81b22] disabled:opacity-60">
          {saving ? "Đang lưu..." : isEdit ? "Lưu thay đổi" : "Tạo chương trình"}
        </button>
        <button type="button" onClick={onCancel} className="border border-gray-300 px-3 py-[6px]">
          Hủy
        </button>
      </div>
    </form>
  );
}

export default PromotionProgram;
