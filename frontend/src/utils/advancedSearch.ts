import type { SearchCondition, SearchField, SearchGroup } from "../types/type";

/** Giá trị đang nhập của một ô lọc trong khung tìm kiếm nâng cao. */
export type FieldState = { values: string[]; text: string; from: string; to: string };
export type FormState = Record<string, FieldState>;

export const blankField = (): FieldState => ({ values: [], text: "", from: "", to: "" });

export const cleanGroups = (groups: SearchGroup[]): SearchGroup[] => groups
  .map((group) => ({ ...group, conditions: group.conditions.map((condition) => ({
    ...condition, value: condition.value.trim(),
  })).filter((condition) => condition.field && condition.value !== "") }))
  .filter((group) => group.conditions.length > 0);

/** URL data is untrusted. A malformed filter must not crash the management page. */
export const parseSearchGroups = (raw: string | null): SearchGroup[] => {
  if (!raw) return [];
  try {
    const groups: unknown = JSON.parse(raw);
    if (!Array.isArray(groups)) return [];
    const operators = new Set(["=", "!=", ">", "<", ">=", "<=", "contains"]);
    const valid = groups.every((group) => group && (group.logic === "AND" || group.logic === "OR")
      && (group.not === undefined || typeof group.not === "boolean")
      && Array.isArray(group.conditions) && group.conditions.every((condition: SearchCondition | null) => condition
        && typeof condition.field === "string" && typeof condition.value === "string"
        && operators.has(condition.operator)));
    return valid ? cleanGroups(groups) : [];
  } catch {
    return [];
  }
};

/*
 * Mỗi ô lọc thành một nhóm điều kiện gửi lên backend (các nhóm nối bằng AND):
 *  - danh sách chọn nhiều giá trị -> (field = a OR field = b)
 *  - chữ                          -> field contains "…"
 *  - số / ngày "từ … đến …"       -> (field >= từ AND field <= đến)
 */
export const formToGroups = (form: FormState, fields: SearchField[]): SearchGroup[] =>
  fields.flatMap<SearchGroup>((f) => {
    const s = form[f.key];
    if (!s) return [];
    if (f.type === "select") {
      return s.values.length
        ? [{ logic: "OR", conditions: s.values.map((v) => ({ field: f.key, operator: "=" as const, value: v })) }]
        : [];
    }
    if (f.type === "text") {
      const text = s.text.trim();
      return text ? [{ logic: "AND", conditions: [{ field: f.key, operator: "contains", value: text }] }] : [];
    }
    const conditions: SearchCondition[] = [];
    if (s.from.trim() !== "") conditions.push({ field: f.key, operator: ">=", value: s.from.trim() });
    if (s.to.trim() !== "") conditions.push({ field: f.key, operator: "<=", value: s.to.trim() });
    return conditions.length ? [{ logic: "AND", conditions }] : [];
  });

/** Bộ lọc đang lưu trên URL -> giá trị hiển thị lại trong các ô lọc. */
export const groupsToForm = (groups: SearchGroup[], fields: SearchField[]): FormState => {
  const form: FormState = {};
  for (const g of groups) {
    if (g.not) continue;
    for (const c of g.conditions) {
      const f = fields.find((x) => x.key === c.field);
      if (!f) continue;
      const s = (form[c.field] ??= blankField());
      if (c.operator === ">=" || c.operator === ">") s.from = c.value;
      else if (c.operator === "<=" || c.operator === "<") s.to = c.value;
      else if (f.type === "select" && c.operator === "=") s.values.push(c.value);
      else if (f.type === "text") s.text = c.value;
    }
  }
  return form;
};

/** Báo lỗi khi "từ" lớn hơn "đến" ở ô khoảng giá trị. */
export const rangeError = (s: FieldState | undefined, field: SearchField): string => {
  if (!s || s.from === "" || s.to === "" || (field.type !== "number" && field.type !== "date")) return "";
  const bad = field.type === "number" ? Number(s.from) > Number(s.to) : s.from > s.to;
  return bad ? "Giá trị “từ” phải nhỏ hơn hoặc bằng “đến”" : "";
};

export const formatFilterValue = (field: SearchField | undefined, value: string) => {
  if (field?.type === "number") return `${Number(value).toLocaleString("vi-VN")}${field.unit ?? ""}`;
  if (field?.type === "date") return value.slice(0, 10).split("-").reverse().join("/");
  if (field?.type === "select") return field.options?.find((o) => o.value === value)?.label ?? value;
  return value;
};

/** Nhãn ngắn của một bộ lọc đang áp dụng, ví dụ "Trạng thái: Đang chạy, Sắp diễn ra" hay "Mức giảm: 10 – 50". */
export const describeGroup = (group: SearchGroup, fields: SearchField[]): string => {
  const conds = group.conditions.filter((c) => c.field && c.value !== "");
  if (!conds.length) return "";
  const labelOf = (key: string) => fields.find((x) => x.key === key)?.label ?? key;
  const fieldOf = (key: string) => fields.find((x) => x.key === key);
  const sameField = conds.every((c) => c.field === conds[0].field);
  if (!sameField || group.not) {
    const text = conds.map((c) => `${labelOf(c.field)}: ${formatFilterValue(fieldOf(c.field), c.value)}`)
      .join(group.logic === "OR" ? " hoặc " : ", ");
    return group.not ? `Loại trừ ${text}` : text;
  }
  const f = fieldOf(conds[0].field);
  const label = labelOf(conds[0].field);
  const from = conds.find((c) => c.operator === ">=" || c.operator === ">")?.value;
  const to = conds.find((c) => c.operator === "<=" || c.operator === "<")?.value;
  if (from !== undefined && to !== undefined) {
    return `${label}: ${formatFilterValue(f, from)} – ${formatFilterValue(f, to)}`;
  }
  if (from !== undefined) return `${label}: từ ${formatFilterValue(f, from)}`;
  if (to !== undefined) return `${label}: đến ${formatFilterValue(f, to)}`;
  return `${label}: ${conds.map((c) => formatFilterValue(f, c.value)).join(", ")}`;
};
