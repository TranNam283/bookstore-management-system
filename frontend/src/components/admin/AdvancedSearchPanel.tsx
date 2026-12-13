import { memo, useEffect, useRef, useState } from "react";
import { TbAdjustmentsHorizontal, TbCheck, TbChevronDown, TbX } from "react-icons/tb";
import type { SearchField, SearchGroup } from "../../types/type";
import {
  blankField, describeGroup, formToGroups, groupsToForm, rangeError,
} from "../../utils/advancedSearch";
import type { FieldState, FormState } from "../../utils/advancedSearch";

type Props = {
  fields: SearchField[];
  value: SearchGroup[];
  onApply: (groups: SearchGroup[]) => void;
  /** Ô tìm nhanh đặt chung thanh với bộ lọc (để trang chỉ có một chỗ tìm kiếm). */
  search?: React.ReactNode;
  resultCount?: number;
  isLoading?: boolean;
  hasError?: boolean;
};

const controlClass =
  "h-8 w-full min-w-0 border border-gray-300 bg-white px-2 text-[13px] text-gray-800 outline-none focus:border-[#C62028]";

/** Ô chọn nhiều giá trị: danh sách thả xuống có ô tích. */
function MultiSelect({ field, selected, onChange }: {
  field: SearchField;
  selected: string[];
  onChange: (values: string[]) => void;
}) {
  const [open, setOpen] = useState(false);
  const ref = useRef<HTMLDivElement>(null);

  useEffect(() => {
    if (!open) return;
    const close = (e: MouseEvent) => {
      if (ref.current && !ref.current.contains(e.target as Node)) setOpen(false);
    };
    const esc = (e: KeyboardEvent) => e.key === "Escape" && setOpen(false);
    document.addEventListener("mousedown", close);
    document.addEventListener("keydown", esc);
    return () => {
      document.removeEventListener("mousedown", close);
      document.removeEventListener("keydown", esc);
    };
  }, [open]);

  const options = field.options ?? [];
  const labelOf = (v: string) => options.find((o) => o.value === v)?.label ?? v;
  const summary =
    selected.length === 0 ? "Tất cả" : selected.length <= 2 ? selected.map(labelOf).join(", ") : `Đã chọn ${selected.length}`;
  const toggle = (v: string) => onChange(selected.includes(v) ? selected.filter((x) => x !== v) : [...selected, v]);

  return (
    <div ref={ref} className="relative">
      <button
        type="button"
        aria-haspopup="listbox"
        aria-expanded={open}
        onClick={() => setOpen((o) => !o)}
        className={`${controlClass} flex items-center justify-between gap-2 text-left`}
      >
        <span className={`truncate !text-[13px] ${selected.length ? "text-gray-900" : "text-gray-500"}`}>{summary}</span>
        <TbChevronDown size={14} className={`shrink-0 text-gray-500 ${open ? "rotate-180" : ""}`} />
      </button>
      {open && (
        <div role="listbox" aria-multiselectable className="absolute left-0 right-0 top-[34px] z-30 max-h-[240px] overflow-auto border border-gray-300 bg-white py-1 shadow-md">
          {options.map((o) => {
            const checked = selected.includes(o.value);
            return (
              <button
                key={o.value}
                type="button"
                role="option"
                aria-selected={checked}
                onClick={() => toggle(o.value)}
                className="flex w-full items-center gap-2 px-2.5 py-[6px] text-left text-[13px] hover:bg-gray-50"
              >
                <span
                  className={`flex h-[15px] w-[15px] shrink-0 items-center justify-center border ${
                    checked ? "border-[#C62028] bg-[#C62028] text-white" : "border-gray-400 bg-white"
                  }`}
                >
                  {checked && <TbCheck size={12} />}
                </span>
                <span className="truncate !text-[13px]">{o.label}</span>
              </button>
            );
          })}
          {selected.length > 0 && (
            <button
              type="button"
              onClick={() => onChange([])}
              className="mt-1 w-full border-t border-gray-100 px-2.5 py-[6px] text-left text-[12.5px] text-gray-600 hover:text-[#C62028]"
            >
              Bỏ chọn
            </button>
          )}
        </div>
      )}
    </div>
  );
}

/** Khung tìm kiếm nâng cao dạng form: mỗi tiêu chí một ô, các tiêu chí kết hợp với nhau. */
function AdvancedSearchPanel({ fields, value, onApply, search, resultCount, isLoading, hasError }: Props) {
  const [open, setOpen] = useState(false);
  const [form, setForm] = useState<FormState>(() => groupsToForm(value, fields));

  // bộ lọc trên URL đổi (áp dụng, bỏ một nhãn, xóa) -> nạp lại các ô
  const valueKey = JSON.stringify(value);
  useEffect(() => {
    setForm(groupsToForm(value, fields));
    // eslint-disable-next-line react-hooks/exhaustive-deps
  }, [valueKey]);

  const set = (key: string, patch: Partial<FieldState>) =>
    setForm((prev) => ({ ...prev, [key]: { ...(prev[key] ?? blankField()), ...patch } }));

  const errors = Object.fromEntries(fields.map((f) => [f.key, rangeError(form[f.key], f)]));
  const hasRangeError = Object.values(errors).some(Boolean);

  const apply = () => {
    if (hasRangeError) return;
    onApply(formToGroups(form, fields));
    setOpen(false);
  };

  const reset = () => {
    setForm({});
    onApply([]);
  };

  const tags = value.map((g) => describeGroup(g, fields));
  const activeCount = tags.filter(Boolean).length;

  // ô chữ (mã, tên) trước, rồi danh sách chọn, khoảng số / ngày sau
  const order: Record<SearchField["type"], number> = { text: 0, select: 1, number: 2, date: 3 };
  const sortedFields = [...fields].sort((a, b) => order[a.type] - order[b.type]);

  return (
    <div className="border border-gray-300 bg-white text-[13px]">
      <div className="flex flex-wrap items-center gap-2 px-2 py-1.5">
        {search}
        <button
          type="button"
          aria-expanded={open}
          onClick={() => setOpen((o) => !o)}
          className={`inline-flex h-[30px] items-center gap-1.5 border px-2.5 text-[12.5px] font-medium ${
            open || activeCount ? "border-[#C62028] text-[#C62028]" : "border-gray-300 text-gray-700 hover:bg-gray-50"
          }`}
        >
          <TbAdjustmentsHorizontal size={15} />
          Tìm kiếm nâng cao
          {activeCount > 0 && (
            <span className="bg-[#C62028] px-1.5 !text-[11px] font-semibold text-white">{activeCount}</span>
          )}
          <TbChevronDown size={14} className={open ? "rotate-180" : ""} />
        </button>

        {tags.map(
          (tag, gi) =>
            tag && (
              <span
                key={gi}
                className="inline-flex max-w-full items-center gap-1 border border-gray-300 bg-[#f7f8fa] px-2 py-[3px] !text-[12px] text-gray-800"
              >
                <span className="truncate !text-[12px]">{tag}</span>
                <button
                  type="button"
                  onClick={() => onApply(value.filter((_, i) => i !== gi))}
                  className="text-gray-400 hover:text-[#C62028]"
                  aria-label={`Bỏ bộ lọc ${tag}`}
                >
                  <TbX size={13} />
                </button>
              </span>
            ),
        )}
        {activeCount > 0 && (
          <button type="button" onClick={reset} className="text-[12px] text-gray-600 hover:text-[#C62028] hover:underline">
            Xóa bộ lọc
          </button>
        )}

        {resultCount !== undefined && (
          <div role="status" className="ml-auto text-[12px] text-gray-500">
            {hasError ? (
              "Chưa tải được kết quả"
            ) : isLoading ? (
              "Đang tìm kiếm…"
            ) : (
              <>
                <strong className="font-semibold text-gray-800">{resultCount.toLocaleString("vi-VN")}</strong> kết quả
              </>
            )}
          </div>
        )}
      </div>

      {open && (
        <form
          onSubmit={(e) => {
            e.preventDefault();
            apply();
          }}
          className="border-t border-gray-200 bg-[#fafbfc] px-3 py-3"
        >
          <div className="grid grid-cols-[repeat(auto-fill,minmax(240px,1fr))] gap-x-4 gap-y-3">
            {sortedFields.map((f) => {
              const s = form[f.key] ?? blankField();
              const error = errors[f.key];
              const inputType = f.type === "date" ? "date" : "number";
              return (
                <div key={f.key} className="min-w-0">
                  <div className="mb-1 text-[12px] font-medium text-gray-600">
                    {f.label}
                    {f.unit && f.type === "number" ? ` (${f.unit})` : ""}
                  </div>
                  {f.type === "select" ? (
                    <MultiSelect field={f} selected={s.values} onChange={(values) => set(f.key, { values })} />
                  ) : f.type === "text" ? (
                    <input
                      type="text"
                      aria-label={f.label}
                      value={s.text}
                      onChange={(e) => set(f.key, { text: e.target.value })}
                      placeholder={`Nhập ${f.label.toLowerCase()}`}
                      className={controlClass}
                    />
                  ) : (
                    <div className="flex items-center gap-1.5">
                      <input
                        type={inputType}
                        aria-label={`${f.label} từ`}
                        value={s.from}
                        min={f.min}
                        max={f.max}
                        step={f.step}
                        onChange={(e) => set(f.key, { from: e.target.value })}
                        placeholder="Từ"
                        className={`${controlClass} ${error ? "border-red-400" : ""}`}
                      />
                      <span className="!text-[13px] text-gray-400">–</span>
                      <input
                        type={inputType}
                        aria-label={`${f.label} đến`}
                        value={s.to}
                        min={f.min}
                        max={f.max}
                        step={f.step}
                        onChange={(e) => set(f.key, { to: e.target.value })}
                        placeholder="Đến"
                        className={`${controlClass} ${error ? "border-red-400" : ""}`}
                      />
                    </div>
                  )}
                  {error && <p className="mt-1 !text-[11.5px] text-red-600">{error}</p>}
                </div>
              );
            })}
          </div>

          <div className="mt-3 flex items-center justify-end gap-2 border-t border-gray-200 pt-3">
            <button
              type="button"
              onClick={reset}
              className="h-8 border border-gray-300 bg-white px-4 text-[13px] text-gray-700 hover:bg-gray-50"
            >
              Đặt lại
            </button>
            <button
              type="submit"
              disabled={hasRangeError}
              className="h-8 bg-[#C62028] px-5 text-[13px] font-medium text-white hover:bg-[#a81b22] disabled:opacity-50"
            >
              Tìm kiếm
            </button>
          </div>
        </form>
      )}
    </div>
  );
}

export default memo(AdvancedSearchPanel);
