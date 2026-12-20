import { useMemo, useState } from "react";
import toast from "react-hot-toast";
import useAdvancedSearch from "../../../hooks/admin/useAdvancedSearch";
import useGetCategories1 from "../../../hooks/admin/useGetCategories1";
import type { AdvancedSearchRequest, Book } from "../../../types/type";
import { formatNumber } from "../../../utils/format";
import { PROMO_SCOPE, describeDiscount } from "../../../utils/labels";
import { normalizeText } from "../../../utils/text";
import { type PartKind, type RuleDraft, type VoucherDraft, describeRule, money } from "./programDrafts";
import { ORDER_PRESETS, PRODUCT_PRESETS, VOUCHER_PRESETS } from "./programTemplates";

const input = "w-full border border-gray-300 px-2 py-[5px] text-[13px] outline-none focus:border-blue-500";
const labelCls = "flex flex-col gap-0.5 text-[12px] text-gray-600";
const num = (v: string) => (v.trim() === "" ? NaN : Number(v));

// Enter trong ô nhập không được gửi form chương trình bên ngoài
const stopEnter = (e: React.KeyboardEvent) => {
  if (e.key === "Enter" && (e.target as HTMLElement).tagName === "INPUT") e.preventDefault();
};

/** Hàng nút "Mẫu nhanh": bấm để điền sẵn mức giảm. */
function Presets<T extends { label: string }>({ items, onPick }: { items: readonly T[]; onPick: (item: T) => void }) {
  return (
    <div className="flex flex-wrap items-center gap-1 text-[12px]">
      <span className="text-gray-500">Mẫu nhanh:</span>
      {items.map((p) => (
        <button
          key={p.label}
          type="button"
          onClick={() => onPick(p)}
          className="border border-gray-300 bg-white px-1.5 py-[1px] hover:border-[#C62028] hover:text-[#C62028]"
        >
          {p.label}
        </button>
      ))}
    </div>
  );
}

function EditorButtons({ saving, onSave, onCancel }: { saving?: boolean; onSave: () => void; onCancel: () => void }) {
  return (
    <div className="flex gap-2 pt-1">
      <button type="button" onClick={onSave} disabled={saving} className="bg-[#C62028] px-3 py-[4px] text-white hover:bg-[#a81b22] disabled:opacity-60">
        {saving ? "Đang lưu..." : "Lưu"}
      </button>
      <button type="button" onClick={onCancel} className="border border-gray-300 px-3 py-[4px]">
        Hủy
      </button>
    </div>
  );
}

/** Form 1 quy tắc: giảm theo sản phẩm (chọn phạm vi) hoặc giảm theo hóa đơn (đơn tối thiểu). */
function RuleEditor({
  kind,
  initial,
  saving,
  onSave,
  onCancel,
}: {
  kind: PartKind;
  initial?: RuleDraft;
  saving?: boolean;
  onSave: (rule: RuleDraft) => void;
  onCancel: () => void;
}) {
  const isOrder = kind === "order";
  const unit = isOrder ? "đơn" : "cuốn";
  const { categories } = useGetCategories1();
  const bookRequest: AdvancedSearchRequest = useMemo(() => ({ groups: [], page: 1, limit: 500 }), []);
  const { items: books } = useAdvancedSearch<Book>("/api/book/admin/search", bookRequest);
  const [bookKeyword, setBookKeyword] = useState("");
  const [form, setForm] = useState({
    scope: initial?.scope ?? (isOrder ? "ORDER" : "ALL"),
    discountType: initial?.discountType ?? (isOrder ? "FIXED" : "PERCENT"),
    discountValue: initial ? String(initial.discountValue) : "",
    maxDiscount: initial?.maxDiscount ? String(initial.maxDiscount) : "",
    minOrderValue: initial?.minOrderValue ? String(initial.minOrderValue) : "",
    categoryIds: initial?.categoryIds ?? [],
    bookIds: initial?.bookIds ?? [],
  });
  const set = (patch: Partial<typeof form>) => setForm((f) => ({ ...f, ...patch }));
  const toggle = (key: "categoryIds" | "bookIds", id: string) =>
    setForm((f) => ({ ...f, [key]: f[key].includes(id) ? f[key].filter((x) => x !== id) : [...f[key], id] }));
  const visibleBooks = books.filter((b) => !bookKeyword || normalizeText(b.title).includes(normalizeText(bookKeyword)));

  const save = () => {
    const value = num(form.discountValue);
    const minOrder = num(form.minOrderValue);
    if (!(value > 0)) return toast.error("Mức giảm phải lớn hơn 0");
    if (form.discountType === "PERCENT" && value > 100) return toast.error("Giảm theo % không được vượt quá 100%");
    if (isOrder && !(minOrder >= 0)) return toast.error("Nhập giá trị đơn tối thiểu");
    if (form.scope === "CATEGORY" && !form.categoryIds.length) return toast.error("Hãy chọn ít nhất 1 thể loại");
    if (form.scope === "BOOK" && !form.bookIds.length) return toast.error("Hãy chọn ít nhất 1 cuốn sách");
    onSave({
      id: initial?.id,
      scope: form.scope,
      discountType: form.discountType,
      discountValue: value,
      maxDiscount: form.discountType === "PERCENT" && form.maxDiscount ? Number(form.maxDiscount) : null,
      minOrderValue: isOrder ? minOrder : 0,
      categoryIds: form.categoryIds,
      categoryNames: categories.filter((c) => form.categoryIds.includes(c.id ?? "")).map((c) => c.name.trim()),
      bookIds: form.bookIds,
    });
  };

  type Preset = { discountType: "PERCENT" | "FIXED"; discountValue: number; maxDiscount?: number; minOrderValue?: number };
  const pick = (p: Preset) =>
    set({
      discountType: p.discountType,
      discountValue: String(p.discountValue),
      maxDiscount: p.maxDiscount ? String(p.maxDiscount) : "",
      ...(isOrder ? { minOrderValue: String(p.minOrderValue ?? 0) } : {}),
    });

  return (
    <div onKeyDown={stopEnter} className="space-y-2 border border-blue-200 bg-blue-50/40 p-2">
      <Presets<Preset & { label: string }> items={isOrder ? ORDER_PRESETS : PRODUCT_PRESETS} onPick={pick} />
      <div className="grid grid-cols-2 gap-2">
        <label className={labelCls}>
          Hình thức giảm
          <select className={input} value={form.discountType} onChange={(e) => set({ discountType: e.target.value as "PERCENT" | "FIXED" })}>
            <option value="PERCENT">{isOrder ? "Giảm % giá trị đơn" : "Giảm % giá bán"}</option>
            <option value="FIXED">Giảm số tiền / {unit}</option>
          </select>
        </label>
        <label className={labelCls}>
          {form.discountType === "PERCENT" ? "Phần trăm giảm (%) *" : `Số tiền giảm / ${unit} (đ) *`}
          <input className={input} type="number" min={1} value={form.discountValue} onChange={(e) => set({ discountValue: e.target.value })} />
        </label>
        {form.discountType === "PERCENT" && (
          <label className={labelCls}>
            Giảm tối đa / {unit} (đ)
            <input className={input} type="number" min={0} value={form.maxDiscount} onChange={(e) => set({ maxDiscount: e.target.value })} />
          </label>
        )}
        {isOrder && (
          <label className={labelCls}>
            Giá trị đơn tối thiểu (đ) *
            <input className={input} type="number" min={0} value={form.minOrderValue} onChange={(e) => set({ minOrderValue: e.target.value })} />
          </label>
        )}
      </div>

      {!isOrder && (
        <div className="space-y-1">
          <div className="text-[12px] text-gray-600">Áp dụng cho</div>
          <div className="flex gap-3">
            {(["ALL", "CATEGORY", "BOOK"] as const).map((s) => (
              <label key={s} className="flex items-center gap-1">
                <input type="radio" checked={form.scope === s} onChange={() => set({ scope: s })} /> {PROMO_SCOPE[s]}
              </label>
            ))}
          </div>
          {form.scope === "CATEGORY" && (
            <div className="grid max-h-[150px] grid-cols-2 gap-1 overflow-auto border border-gray-200 bg-white p-2">
              {categories.map((c) => (
                <label key={c.id} className="flex items-center gap-1">
                  <input type="checkbox" checked={form.categoryIds.includes(c.id ?? "")} onChange={() => toggle("categoryIds", c.id ?? "")} />
                  {c.name}
                </label>
              ))}
            </div>
          )}
          {form.scope === "BOOK" && (
            <div className="border border-gray-200 bg-white p-2">
              <input
                type="search"
                value={bookKeyword}
                onChange={(e) => setBookKeyword(e.target.value)}
                placeholder={`Tìm sách... (đã chọn ${form.bookIds.length})`}
                className={`${input} mb-1`}
              />
              <div className="max-h-[170px] space-y-0.5 overflow-auto">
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
      <EditorButtons saving={saving} onSave={save} onCancel={onCancel} />
    </div>
  );
}

/** Form 1 voucher: mã khách nhập khi thanh toán. */
function VoucherEditor({
  initial,
  saving,
  onSave,
  onCancel,
}: {
  initial?: VoucherDraft;
  saving?: boolean;
  onSave: (voucher: VoucherDraft) => void;
  onCancel: () => void;
}) {
  const [form, setForm] = useState({
    code: initial?.code ?? "",
    name: initial?.name ?? "",
    description: initial?.description ?? "",
    discountType: initial?.discountType ?? "FIXED",
    discountValue: initial ? String(initial.discountValue) : "",
    maxDiscount: initial?.maxDiscount ? String(initial.maxDiscount) : "",
    minOrderValue: initial ? String(initial.minOrderValue) : "0",
    usageLimit: initial ? String(initial.usageLimit) : "100",
    perUserLimit: initial ? String(initial.perUserLimit) : "1",
  });
  const set = (patch: Partial<typeof form>) => setForm((f) => ({ ...f, ...patch }));

  const save = () => {
    const value = num(form.discountValue);
    if (!/^[A-Za-z0-9_-]{3,30}$/.test(form.code.trim())) return toast.error("Mã voucher gồm 3 - 30 ký tự chữ, số, dấu gạch");
    if (!form.name.trim()) return toast.error("Nhập tên voucher");
    if (!(value > 0)) return toast.error("Mức giảm phải lớn hơn 0");
    if (form.discountType === "PERCENT" && value > 100) return toast.error("Giảm theo % không được vượt quá 100%");
    if (!(num(form.usageLimit) > 0) || !(num(form.perUserLimit) > 0)) return toast.error("Số lượt dùng phải lớn hơn 0");
    onSave({
      id: initial?.id,
      code: form.code.trim().toUpperCase(),
      name: form.name.trim(),
      description: form.description.trim(),
      discountType: form.discountType,
      discountValue: value,
      maxDiscount: form.discountType === "PERCENT" && form.maxDiscount ? Number(form.maxDiscount) : null,
      minOrderValue: Number(form.minOrderValue || 0),
      usageLimit: Number(form.usageLimit),
      perUserLimit: Number(form.perUserLimit),
      usedCount: initial?.usedCount ?? 0,
    });
  };

  return (
    <div onKeyDown={stopEnter} className="space-y-2 border border-blue-200 bg-blue-50/40 p-2">
      <Presets
        items={VOUCHER_PRESETS}
        onPick={(p) =>
          set({
            // mã, tên chỉ điền khi đang trống để không ghi đè mã đã gõ
            code: form.code || p.code,
            name: form.name || p.name,
            discountType: p.discountType,
            discountValue: String(p.discountValue),
            maxDiscount: "maxDiscount" in p ? String(p.maxDiscount) : "",
            minOrderValue: String(p.minOrderValue),
            usageLimit: String(p.usageLimit),
            perUserLimit: String(p.perUserLimit),
          })
        }
      />
      <div className="grid grid-cols-2 gap-2">
        <label className={labelCls}>
          Mã voucher *
          <input className={input} value={form.code} onChange={(e) => set({ code: e.target.value.toUpperCase() })} maxLength={30} placeholder="TET50K" />
        </label>
        <label className={labelCls}>
          Tên voucher *
          <input className={input} value={form.name} onChange={(e) => set({ name: e.target.value })} maxLength={150} />
        </label>
        <label className={labelCls}>
          Hình thức giảm
          <select className={input} value={form.discountType} onChange={(e) => set({ discountType: e.target.value as "PERCENT" | "FIXED" })}>
            <option value="FIXED">Giảm số tiền</option>
            <option value="PERCENT">Giảm % giá trị đơn</option>
          </select>
        </label>
        <label className={labelCls}>
          {form.discountType === "PERCENT" ? "Phần trăm giảm (%) *" : "Số tiền giảm (đ) *"}
          <input className={input} type="number" min={1} value={form.discountValue} onChange={(e) => set({ discountValue: e.target.value })} />
        </label>
        {form.discountType === "PERCENT" && (
          <label className={labelCls}>
            Giảm tối đa (đ)
            <input className={input} type="number" min={0} value={form.maxDiscount} onChange={(e) => set({ maxDiscount: e.target.value })} />
          </label>
        )}
        <label className={labelCls}>
          Đơn tối thiểu (đ)
          <input className={input} type="number" min={0} value={form.minOrderValue} onChange={(e) => set({ minOrderValue: e.target.value })} />
        </label>
        <label className={labelCls}>
          Tổng lượt dùng *
          <input className={input} type="number" min={1} value={form.usageLimit} onChange={(e) => set({ usageLimit: e.target.value })} />
        </label>
        <label className={labelCls}>
          Mỗi khách dùng tối đa *
          <input className={input} type="number" min={1} value={form.perUserLimit} onChange={(e) => set({ perUserLimit: e.target.value })} />
        </label>
      </div>
      <EditorButtons saving={saving} onSave={save} onCancel={onCancel} />
    </div>
  );
}

type Editing = { part: PartKind | "voucher"; index: number | null } | null;

/**
 * 3 phần của chương trình: giảm theo sản phẩm, giảm theo hóa đơn, voucher. Dùng cho cả form tạo
 * chương trình (lưu tạm trên trình duyệt) và chi tiết chương trình (lưu ngay lên server).
 * onSave... trả về true khi lưu xong để đóng form.
 */
export function ProgramParts({
  productRules,
  orderRules,
  vouchers,
  editable,
  saving,
  onSaveRule,
  onDeleteRule,
  onSaveVoucher,
  onDeleteVoucher,
}: {
  productRules: RuleDraft[];
  orderRules: RuleDraft[];
  vouchers: VoucherDraft[];
  editable: boolean;
  saving?: boolean;
  onSaveRule: (kind: PartKind, rule: RuleDraft, index: number | null) => Promise<boolean> | boolean;
  onDeleteRule: (kind: PartKind, index: number) => void;
  onSaveVoucher: (voucher: VoucherDraft, index: number | null) => Promise<boolean> | boolean;
  onDeleteVoucher: (index: number) => void;
}) {
  const [editing, setEditing] = useState<Editing>(null);
  const isEditing = (part: PartKind | "voucher", index: number | null) =>
    editing?.part === part && editing.index === index;

  const saveRule = async (kind: PartKind, rule: RuleDraft, index: number | null) => {
    if (await onSaveRule(kind, rule, index)) setEditing(null);
  };
  const saveVoucher = async (voucher: VoucherDraft, index: number | null) => {
    if (await onSaveVoucher(voucher, index)) setEditing(null);
  };

  const header = (no: string, title: string, count: number, part: PartKind | "voucher", hint: string) => (
    <div className="flex items-center justify-between border-b border-gray-200 pb-1">
      <div>
        <b className="text-gray-800">
          {no} {title} ({count})
        </b>
        <div className="text-[11.5px] text-gray-500">{hint}</div>
      </div>
      {editable && (
        <button
          type="button"
          onClick={() => setEditing({ part, index: null })}
          className="shrink-0 border border-[#C62028] px-2 py-[2px] text-[12px] font-medium text-[#C62028] hover:bg-red-50"
        >
          + Thêm
        </button>
      )}
    </div>
  );

  const rowActions = (onEdit: () => void, onDelete: () => void) =>
    editable && (
      <span className="flex shrink-0 gap-2 text-[12px]">
        <button type="button" onClick={onEdit} className="text-blue-700 hover:underline">
          Sửa
        </button>
        <button type="button" onClick={onDelete} className="text-red-700 hover:underline">
          Xóa
        </button>
      </span>
    );

  const ruleSection = (kind: PartKind, rules: RuleDraft[]) => (
    <section className="space-y-1.5">
      {kind === "product"
        ? header("①", "Giảm theo sản phẩm", rules.length, kind, "Giảm giá từng cuốn: mọi sách, theo thể loại hoặc sách chỉ định")
        : header("②", "Giảm theo hóa đơn", rules.length, kind, "Đơn đạt giá trị tối thiểu được giảm, tự áp dụng khi thanh toán")}
      {rules.map((r, i) =>
        isEditing(kind, i) ? (
          <RuleEditor key={r.id ?? i} kind={kind} initial={r} saving={saving} onSave={(rule) => saveRule(kind, rule, i)} onCancel={() => setEditing(null)} />
        ) : (
          <div key={r.id ?? i} className="flex items-start justify-between gap-2 border border-gray-200 px-2 py-1">
            <span>{describeRule(r)}</span>
            {rowActions(() => setEditing({ part: kind, index: i }), () => onDeleteRule(kind, i))}
          </div>
        ),
      )}
      {isEditing(kind, null) && (
        <RuleEditor kind={kind} saving={saving} onSave={(rule) => saveRule(kind, rule, null)} onCancel={() => setEditing(null)} />
      )}
      {!rules.length && !isEditing(kind, null) && <p className="text-[12px] text-gray-400">Chưa có</p>}
    </section>
  );

  return (
    <div className="space-y-3">
      {ruleSection("product", productRules)}
      {ruleSection("order", orderRules)}
      <section className="space-y-1.5">
        {header("③", "Voucher", vouchers.length, "voucher", "Mã giảm giá khách nhập ở trang thanh toán")}
        {vouchers.map((v, i) =>
          isEditing("voucher", i) ? (
            <VoucherEditor key={v.id ?? i} initial={v} saving={saving} onSave={(voucher) => saveVoucher(voucher, i)} onCancel={() => setEditing(null)} />
          ) : (
            <div key={v.id ?? i} className="flex items-start justify-between gap-2 border border-gray-200 px-2 py-1">
              <div>
                <span className="mr-1 border border-dashed border-[#C62028] px-1.5 font-mono font-bold tracking-wider text-[#C62028]">{v.code}</span>
                {v.name}
                <div className="text-[12px] text-gray-600">
                  Giảm {describeDiscount(v.discountType, v.discountValue, v.maxDiscount)}
                  {v.minOrderValue > 0 && ` cho đơn từ ${money(v.minOrderValue)}`} · đã dùng {formatNumber(v.usedCount)}/
                  {formatNumber(v.usageLimit)} lượt · mỗi khách {v.perUserLimit} lần
                </div>
              </div>
              {rowActions(() => setEditing({ part: "voucher", index: i }), () => onDeleteVoucher(i))}
            </div>
          ),
        )}
        {isEditing("voucher", null) && (
          <VoucherEditor saving={saving} onSave={(voucher) => saveVoucher(voucher, null)} onCancel={() => setEditing(null)} />
        )}
        {!vouchers.length && !isEditing("voucher", null) && <p className="text-[12px] text-gray-400">Chưa có</p>}
      </section>
    </div>
  );
}
