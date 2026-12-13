import { useEffect, useMemo, useState } from "react";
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
import useGetCategories1 from "../../../hooks/admin/useGetCategories1";
import useAdminRole from "../../../hooks/admin/useAdminRole";
import { adminAuthHeader } from "../../../utils/adminAuth";
import type {
  AdvancedSearchRequest,
  Book,
  Promotion as PromotionType,
  PromotionDetail,
  SearchField,
} from "../../../types/type";
import { ORDER_STATUS, formatDate, formatDateTime, formatMoney, formatNumber } from "../../../utils/format";
import { ORDER_STATUS_TONE, PROMO_SCOPE, PROMO_STATE, describeDiscount } from "../../../utils/labels";
import { normalizeText } from "../../../utils/text";

const API = `${import.meta.env.VITE_BACKEND_URL}/api/promotion`;
const fetcher = (url: string) => axios.get(url).then((r) => r.data);

/** product: khuyến mãi theo sản phẩm (giảm / cuốn); order: khuyến mãi theo hóa đơn (giảm trên cả đơn). */
type Kind = "product" | "order";

const KIND_TITLE: Record<Kind, string> = {
  product: "Khuyến mãi theo sản phẩm",
  order: "Khuyến mãi theo hóa đơn",
};

type FormState = {
  id?: string;
  code: string;
  name: string;
  description: string;
  discountType: "PERCENT" | "FIXED";
  discountValue: string;
  maxDiscount: string;
  minOrderValue: string;
  scope: PromotionType["scope"];
  startAt: string;
  endAt: string;
  status: number;
  categoryIds: string[];
  bookIds: string[];
};

const toInputDate = (v?: string | null) => (v ? v.slice(0, 16) : "");

const emptyForm = (kind: Kind): FormState => {
  const now = new Date();
  const pad = (n: number) => String(n).padStart(2, "0");
  const start = `${now.getFullYear()}-${pad(now.getMonth() + 1)}-${pad(now.getDate())}T00:00`;
  const endDate = new Date(now.getTime() + 14 * 86400000);
  const end = `${endDate.getFullYear()}-${pad(endDate.getMonth() + 1)}-${pad(endDate.getDate())}T23:59`;
  return {
    code: "",
    name: "",
    description: "",
    discountType: "PERCENT",
    discountValue: "",
    maxDiscount: "",
    minOrderValue: "",
    scope: kind === "order" ? "ORDER" : "ALL",
    startAt: start,
    endAt: end,
    status: 1,
    categoryIds: [],
    bookIds: [],
  };
};

const fromPromotion = (p: PromotionType): FormState => ({
  id: p.id,
  code: p.code,
  name: p.name,
  description: p.description ?? "",
  discountType: p.discountType,
  discountValue: String(p.discountValue),
  maxDiscount: p.maxDiscount ? String(p.maxDiscount) : "",
  minOrderValue: p.minOrderValue ? String(p.minOrderValue) : "",
  scope: p.scope,
  startAt: toInputDate(p.startAt),
  endAt: toInputDate(p.endAt),
  status: p.status,
  categoryIds: p.categoryIds,
  bookIds: p.bookIds,
});

const minOrderText = (p: PromotionType) => `Đơn từ ${formatMoney(p.minOrderValue ?? 0)}`;

const scopeText = (p: PromotionType) =>
  p.scope === "ORDER"
    ? minOrderText(p)
    : p.scope === "CATEGORY"
    ? `Thể loại: ${p.categoryNames.join(", ")}`
    : p.scope === "BOOK"
      ? `${p.bookIds.length} sách chỉ định`
      : PROMO_SCOPE.ALL;

/** Khuyến mãi theo sản phẩm / theo hóa đơn: danh sách (main) + chi tiết / form thêm, sửa (sub). */
function Promotion({ kind }: { kind: Kind }) {
  const isOrder = kind === "order";
  const { isAdmin } = useAdminRole();
  const { request, groups, applyGroups, sortBy, sortDir, toggleSort, page, limit } =
    useAdvancedSearchState(20);
  // mỗi trang chỉ lấy chương trình đúng loại (phạm vi ORDER hoặc khác ORDER)
  const scopedRequest: AdvancedSearchRequest = useMemo(
    () => ({
      ...request,
      groups: [
        ...request.groups,
        { logic: "AND", conditions: [{ field: "scope", operator: isOrder ? "=" : "!=", value: "ORDER" }] },
      ],
    }),
    [request, isOrder],
  );
  const { items, total, totalPages, summary, isLoading, isValidating, error, mutate } =
    useAdvancedSearch<PromotionType>("/api/promotion/search", scopedRequest);
  const [selectedId, setSelectedId] = useState<string | null>(null);
  const [mode, setMode] = useState<"detail" | "form">("detail");
  const [form, setForm] = useState<FormState>(emptyForm(kind));

  const selected = items.find((p) => p.id === selectedId) ?? (mode === "detail" ? items[0] : undefined);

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
      { key: "discountValue", label: "Mức giảm", type: "number", min: 0 },
      ...(isOrder ? [{ key: "minOrderValue", label: "Đơn tối thiểu", type: "number" as const, min: 0, unit: "đ" }] : []),
      { key: "startAt", label: "Ngày bắt đầu", type: "date" },
      { key: "endAt", label: "Ngày kết thúc", type: "date" },
      ...(isOrder
        ? []
        : [
            {
              key: "scope",
              label: "Phạm vi",
              type: "select" as const,
              options: Object.entries(PROMO_SCOPE)
                .filter(([value]) => value !== "ORDER")
                .map(([value, label]) => ({ value, label })),
            },
          ]),
      {
        key: "discountType",
        label: "Hình thức",
        type: "select",
        options: [
          { value: "PERCENT", label: "Giảm theo %" },
          { value: "FIXED", label: isOrder ? "Giảm số tiền / đơn" : "Giảm số tiền / cuốn" },
        ],
      },
      { key: "orderCount", label: "Số đơn áp dụng", type: "number", min: 0, step: 1, unit: "đơn" },
      { key: "discountTotal", label: "Tiền đã giảm", type: "number", min: 0, unit: "đ" },
      { key: "revenue", label: "Doanh thu", type: "number", min: 0, unit: "đ" },
      ...(isOrder ? [] : [{ key: "category", label: "Thể loại", type: "text" as const }]),
      ...(isOrder ? [] : [{ key: "book", label: "Tên sách áp dụng", type: "text" as const }]),
      { key: "code", label: "Mã chương trình", type: "text" },
      { key: "name", label: "Tên chương trình", type: "text" },
    ],
    [isOrder],
  );

  const openCreate = () => {
    setForm(emptyForm(kind));
    setMode("form");
  };
  const openEdit = (p: PromotionType) => {
    setForm(fromPromotion(p));
    setMode("form");
  };

  const th = (field: string, label: string, className = "") => (
    <SortableTh field={field} label={label} sortBy={sortBy} sortDir={sortDir} onSort={toggleSort} className={className} />
  );

  return (
    <div className="bg-[#f1f4f9] min-h-full">
      <PageHeader
        title={KIND_TITLE[kind]}
        breadcrumb={[{ label: "Khuyến mãi" }, { label: KIND_TITLE[kind] }]}
        actions={
          isAdmin && (
            <button
              type="button"
              onClick={openCreate}
              className="bg-[#C62028] px-3 py-[6px] text-[13px] font-medium text-white hover:bg-[#a81b22]"
            >
              + Tạo chương trình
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

        {error && <div role="alert" className="flex flex-wrap items-center gap-2 border border-red-200 bg-red-50 px-3 py-2 text-[13px] text-red-700">
          Không tải được kết quả tìm kiếm. Vui lòng thử lại.
          <button type="button" onClick={() => mutate()} className="font-semibold underline">Thử lại</button>
          {groups.length > 0 && <button type="button" onClick={() => applyGroups([])} className="ml-auto underline">Xóa bộ lọc nâng cao</button>}
        </div>}

        <div className="grid grid-cols-1 xl:grid-cols-[minmax(0,1fr)_430px] gap-2">
          <div className="bg-white border border-gray-300">
            <div className="overflow-auto max-h-[calc(100vh-300px)]">
              <table className="admin-table">
                <thead>
                  <tr>
                    {th("code", "Mã")}
                    {th("name", "Tên chương trình")}
                    {th("discountValue", "Mức giảm")}
                    {isOrder ? th("minOrderValue", "Điều kiện") : <th>Phạm vi</th>}
                    {th("startAt", "Thời gian")}
                    <th>Trạng thái</th>
                    {th("orderCount", "Số đơn", "num")}
                    {th("discountTotal", "Tiền đã giảm", "num")}
                    {th("revenue", "Doanh thu", "num")}
                  </tr>
                </thead>
                <tbody>
                  {isLoading && items.length === 0 ? (
                    <tr>
                      <td colSpan={9}>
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
                        className={`cursor-pointer ${mode === "detail" && selected?.id === p.id ? "is-selected" : ""}`}
                      >
                        <td className="font-semibold">{p.code}</td>
                        <td className="wrap min-w-[150px]">{p.name}</td>
                        <td className="wrap min-w-[110px] max-w-[150px]">{describeDiscount(p.discountType, p.discountValue, p.maxDiscount, !isOrder)}</td>
                        <td className="wrap min-w-[130px] max-w-[180px] text-[12px]">{scopeText(p)}</td>
                        <td>
                          {formatDate(p.startAt)} – {formatDate(p.endAt)}
                        </td>
                        <td>
                          <Badge tone={PROMO_STATE[p.state]?.tone}>{PROMO_STATE[p.state]?.label}</Badge>
                        </td>
                        <td className="num">{formatNumber(p.orderCount)}</td>
                        <td className="num">{formatNumber(p.discountTotal)}</td>
                        <td className="num font-semibold">{formatNumber(p.revenue)}</td>
                      </tr>
                    ))
                  ) : (
                    <tr>
                      <td colSpan={9} className="py-6 text-center text-gray-500">
                        {error ? "Chưa tải được danh sách chương trình" : <>
                          <p>Không có chương trình phù hợp</p>
                          {groups.length > 0 && <button type="button" onClick={() => applyGroups([])} className="mt-2 text-[12px] text-[#C62028] hover:underline">Xóa bộ lọc nâng cao để tìm lại</button>}
                        </>}
                      </td>
                    </tr>
                  )}
                </tbody>
                {items.length > 0 && (
                  <tfoot>
                    <tr>
                      <td colSpan={6}>Tổng {formatNumber(summary.count)} chương trình (theo bộ lọc)</td>
                      <td className="num">{formatNumber(summary.orderCount)}</td>
                      <td className="num">{formatNumber(summary.discountTotal)}</td>
                      <td className="num">{formatNumber(summary.revenue)}</td>
                    </tr>
                  </tfoot>
                )}
              </table>
            </div>
            <Pagination totalPages={totalPages} currentPage={page} limit={limit} totalItems={total} />
          </div>

          <aside className="bg-white border border-gray-300 self-start xl:sticky xl:top-[60px]">
            {mode === "form" ? (
              <PromotionForm
                kind={kind}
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
              <PromotionDetailPanel
                kind={kind}
                promotion={selected}
                canEdit={isAdmin}
                onEdit={() => openEdit(selected)}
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

/** Chi tiết chương trình: thông tin, hiệu quả, sách được giảm, hóa đơn đã áp dụng. */
function PromotionDetailPanel({
  kind,
  promotion,
  canEdit,
  onEdit,
  onChanged,
}: {
  kind: Kind;
  promotion: PromotionType;
  canEdit: boolean;
  onEdit: () => void;
  onChanged: () => void;
}) {
  const { data, mutate } = useSWR<PromotionDetail>(`${API}/${promotion.id}`, fetcher, {
    revalidateOnFocus: false,
  });
  const isOrder = kind === "order";
  const [bookTab, setTab] = useState<"books" | "orders">("books");
  const tab = isOrder ? "orders" : bookTab;
  const p = data?.promotion ?? promotion;

  const toggleStatus = async () => {
    try {
      await axios.patch(`${API}/${p.id}/status`, { status: p.status === 1 ? 0 : 1 }, { headers: adminAuthHeader() });
      toast.success(p.status === 1 ? "Đã tạm dừng chương trình" : "Đã bật lại chương trình");
      mutate();
      onChanged();
    } catch (err: any) {
      toast.error(err?.response?.data?.message || "Cập nhật thất bại");
    }
  };

  const remove = async () => {
    const result = await Swal.fire({
      title: `Xóa chương trình ${p.code}?`,
      text: "Chỉ xóa được chương trình chưa áp dụng cho hóa đơn nào.",
      icon: "warning",
      showCancelButton: true,
      confirmButtonText: "Xóa",
      cancelButtonText: "Hủy",
    });
    if (!result.isConfirmed) return;
    try {
      await axios.delete(`${API}/${p.id}`, { headers: adminAuthHeader() });
      toast.success("Đã xóa chương trình");
      onChanged();
    } catch (err: any) {
      toast.error(err?.response?.data?.message || "Xóa thất bại");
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
        <dt className="text-gray-500">Mức giảm</dt>
        <dd className="font-semibold">{describeDiscount(p.discountType, p.discountValue, p.maxDiscount, !isOrder)}</dd>
        <dt className="text-gray-500">{isOrder ? "Điều kiện" : "Phạm vi"}</dt>
        <dd>{scopeText(p)}</dd>
        <dt className="text-gray-500">Thời gian</dt>
        <dd>
          {formatDateTime(p.startAt)} → {formatDateTime(p.endAt)}
        </dd>
        <dt className="text-gray-500">Người tạo</dt>
        <dd>{p.createdByName ?? "-"}</dd>
      </dl>

      <div className="grid grid-cols-2 gap-2">
        {[
          { label: "Số đơn áp dụng", value: formatNumber(p.orderCount) },
          { label: isOrder ? "Số cuốn trong đơn" : "Số cuốn bán", value: formatNumber(p.quantity) },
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
            Sửa
          </button>
          {p.state !== "ENDED" && (
            <button type="button" onClick={toggleStatus} className="border border-gray-300 px-3 py-[5px] hover:bg-gray-50">
              {p.status === 1 ? "Tạm dừng" : "Bật lại"}
            </button>
          )}
          <button type="button" onClick={remove} className="ml-auto border border-red-300 px-3 py-[5px] text-red-700 hover:bg-red-50">
            Xóa
          </button>
        </div>
      )}

      <div className="flex border-b border-gray-200">
        {[
          ...(isOrder ? [] : [{ key: "books" as const, label: `Sách được áp dụng (${data?.books.length ?? 0})` }]),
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

      {!data ? (
        <Loading height={40} size={30} color="black" thickness={2} />
      ) : tab === "books" ? (
        <div className="max-h-[360px] overflow-auto">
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
                  <td className="wrap max-w-[220px]">{b.title}</td>
                  <td className="num">{formatNumber(b.price)}</td>
                  <td className="num">{formatNumber(b.promotionDiscount)}</td>
                  <td className="num font-semibold">{formatNumber(b.finalPrice)}</td>
                </tr>
              ))}
            </tbody>
          </table>
        </div>
      ) : data.orders.length ? (
        <div className="max-h-[360px] overflow-auto">
          <table className="admin-table">
            <thead>
              <tr>
                <th>Mã HĐ</th>
                <th>Ngày</th>
                <th>Trạng thái</th>
                <th className="num">SL</th>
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
                  <td className="num">{o.quantity}</td>
                  <td className="num">{formatNumber(o.discountAmount)}</td>
                </tr>
              ))}
            </tbody>
          </table>
        </div>
      ) : (
        <p className="py-4 text-center text-[12px] text-gray-500">Chưa có hóa đơn nào áp dụng chương trình này</p>
      )}
    </div>
  );
}

/** Form thêm / sửa chương trình khuyến mãi. */
function PromotionForm({
  kind,
  form,
  setForm,
  onCancel,
  onSaved,
}: {
  kind: Kind;
  form: FormState;
  setForm: React.Dispatch<React.SetStateAction<FormState>>;
  onCancel: () => void;
  onSaved: (id: string) => void;
}) {
  const isOrder = kind === "order";
  const unit = isOrder ? "đơn" : "cuốn";
  const { categories } = useGetCategories1();
  const bookRequest: AdvancedSearchRequest = useMemo(() => ({ groups: [], page: 1, limit: 500 }), []);
  const { items: books } = useAdvancedSearch<Book>("/api/book/admin/search", bookRequest);
  const [bookKeyword, setBookKeyword] = useState("");
  const [saving, setSaving] = useState(false);

  useEffect(() => setBookKeyword(""), [form.id]);

  const set = <K extends keyof FormState>(key: K, value: FormState[K]) => setForm((f) => ({ ...f, [key]: value }));
  const toggle = (key: "categoryIds" | "bookIds", id: string) =>
    setForm((f) => ({ ...f, [key]: f[key].includes(id) ? f[key].filter((x) => x !== id) : [...f[key], id] }));

  const visibleBooks = books.filter((b) => !bookKeyword || normalizeText(b.title).includes(normalizeText(bookKeyword)));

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
      minOrderValue: isOrder ? Number(form.minOrderValue || 0) : 0,
      scope: isOrder ? "ORDER" : form.scope,
      startAt: form.startAt,
      endAt: form.endAt,
      status: form.status,
      categoryIds: form.scope === "CATEGORY" ? form.categoryIds : [],
      bookIds: form.scope === "BOOK" ? form.bookIds : [],
    };
    try {
      const res = form.id
        ? await axios.put(`${API}/${form.id}`, payload, { headers: adminAuthHeader() })
        : await axios.post(API, payload, { headers: adminAuthHeader() });
      toast.success(form.id ? "Đã cập nhật chương trình" : "Đã tạo chương trình khuyến mãi");
      onSaved(res.data.id);
    } catch (err: any) {
      toast.error(err?.response?.data?.message || "Lưu thất bại");
    } finally {
      setSaving(false);
    }
  };

  const input = "w-full border border-gray-300 px-2 py-[5px] text-[13px] outline-none focus:border-blue-500";
  const label = "flex flex-col gap-0.5 text-[12px] text-gray-600";

  return (
    <form onSubmit={submit} className="space-y-2 p-3 text-[13px]">
      <div className="flex items-center justify-between">
        <b>{form.id ? `Sửa chương trình ${form.code}` : `Tạo ${KIND_TITLE[kind].toLowerCase()}`}</b>
        <button type="button" onClick={onCancel} className="text-[12px] text-gray-600 hover:underline">
          Đóng
        </button>
      </div>
      <div className="grid grid-cols-2 gap-2">
        <label className={label}>
          Mã chương trình *
          <input className={input} value={form.code} onChange={(e) => set("code", e.target.value.toUpperCase())} required maxLength={30} placeholder={isOrder ? "HD-300K" : "KM-TET2027"} />
        </label>
        <label className={label}>
          Trạng thái
          <select className={input} value={form.status} onChange={(e) => set("status", Number(e.target.value))}>
            <option value={1}>Bật</option>
            <option value={0}>Tạm dừng</option>
          </select>
        </label>
        <label className={`${label} col-span-2`}>
          Tên chương trình *
          <input className={input} value={form.name} onChange={(e) => set("name", e.target.value)} required maxLength={150} />
        </label>
        <label className={`${label} col-span-2`}>
          Mô tả
          <input className={input} value={form.description} onChange={(e) => set("description", e.target.value)} maxLength={500} />
        </label>
        <label className={label}>
          Hình thức giảm
          <select className={input} value={form.discountType} onChange={(e) => set("discountType", e.target.value as FormState["discountType"])}>
            <option value="PERCENT">{isOrder ? "Giảm theo % giá trị đơn" : "Giảm theo % giá bán"}</option>
            <option value="FIXED">Giảm số tiền / {unit}</option>
          </select>
        </label>
        <label className={label}>
          {form.discountType === "PERCENT" ? "Phần trăm giảm (%) *" : `Số tiền giảm / ${unit} (đ) *`}
          <input className={input} type="number" min={1} max={form.discountType === "PERCENT" ? 100 : undefined} value={form.discountValue} onChange={(e) => set("discountValue", e.target.value)} required />
        </label>
        {form.discountType === "PERCENT" && (
          <label className={`${label} ${isOrder ? "" : "col-span-2"}`}>
            Giảm tối đa / {unit} (đ)
            <input className={input} type="number" min={0} value={form.maxDiscount} onChange={(e) => set("maxDiscount", e.target.value)} />
          </label>
        )}
        {isOrder && (
          <label className={`${label} ${form.discountType === "PERCENT" ? "" : "col-span-2"}`}>
            Giá trị đơn tối thiểu (đ) *
            <input className={input} type="number" min={0} value={form.minOrderValue} onChange={(e) => set("minOrderValue", e.target.value)} required />
          </label>
        )}
        <label className={label}>
          Bắt đầu *
          <input className={input} type="datetime-local" value={form.startAt} onChange={(e) => set("startAt", e.target.value)} required />
        </label>
        <label className={label}>
          Kết thúc *
          <input className={input} type="datetime-local" value={form.endAt} onChange={(e) => set("endAt", e.target.value)} required />
        </label>
      </div>

      {!isOrder && (
      <div className="space-y-1">
        <div className="text-[12px] text-gray-600">Phạm vi áp dụng</div>
        <div className="flex gap-3">
          {(["ALL", "CATEGORY", "BOOK"] as const).map((s) => (
            <label key={s} className="flex items-center gap-1">
              <input type="radio" checked={form.scope === s} onChange={() => set("scope", s)} /> {PROMO_SCOPE[s]}
            </label>
          ))}
        </div>
        {form.scope === "CATEGORY" && (
          <div className="grid max-h-[160px] grid-cols-2 gap-1 overflow-auto border border-gray-200 p-2">
            {categories.map((c) => (
              <label key={c.id} className="flex items-center gap-1">
                <input type="checkbox" checked={form.categoryIds.includes(c.id ?? "")} onChange={() => toggle("categoryIds", c.id ?? "")} />
                {c.name}
              </label>
            ))}
          </div>
        )}
        {form.scope === "BOOK" && (
          <div className="border border-gray-200 p-2">
            <input
              type="search"
              value={bookKeyword}
              onChange={(e) => setBookKeyword(e.target.value)}
              placeholder={`Tìm sách... (đã chọn ${form.bookIds.length})`}
              className={`${input} mb-1`}
            />
            <div className="max-h-[180px] space-y-0.5 overflow-auto">
              {visibleBooks.map((b) => (
                <label key={b.id} className="flex items-center gap-1">
                  <input type="checkbox" checked={form.bookIds.includes(b.id)} onChange={() => toggle("bookIds", b.id)} />
                  <span className="truncate">{b.title}</span>
                  <span className="ml-auto text-[11px] text-gray-500">{formatNumber(b.price)}</span>
                </label>
              ))}
            </div>
          </div>
        )}
      </div>
      )}

      <div className="flex gap-2 pt-1">
        <button type="submit" disabled={saving} className="bg-[#C62028] px-4 py-[6px] font-medium text-white hover:bg-[#a81b22] disabled:opacity-60">
          {saving ? "Đang lưu..." : form.id ? "Lưu thay đổi" : "Tạo chương trình"}
        </button>
        <button type="button" onClick={onCancel} className="border border-gray-300 px-3 py-[6px]">
          Hủy
        </button>
      </div>
    </form>
  );
}

export default Promotion;
