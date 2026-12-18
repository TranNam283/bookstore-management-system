import type { Book, Category } from "../../../types/type";
import { normalizeText } from "../../../utils/text";
import type { RuleDraft, VoucherDraft } from "./programDrafts";

/** Ngày giờ cho ô datetime-local: hôm nay + n ngày, giờ hh:mm. */
export const inputDate = (addDays: number, time: string) => {
  const d = new Date(Date.now() + addDays * 86400000);
  const pad = (n: number) => String(n).padStart(2, "0");
  return `${d.getFullYear()}-${pad(d.getMonth() + 1)}-${pad(d.getDate())}T${time}`;
};

type RuleSeed = Pick<RuleDraft, "scope" | "discountType" | "discountValue"> & {
  maxDiscount?: number;
  minOrderValue?: number;
  categories?: string[]; // tên thể loại (CATEGORY)
  topBooks?: number; // số sách bán chạy nhất (BOOK)
};

type VoucherSeed = Pick<VoucherDraft, "code" | "name" | "discountType" | "discountValue" | "minOrderValue" | "usageLimit" | "perUserLimit"> & {
  maxDiscount?: number;
  description?: string;
};

export type ProgramTemplate = {
  label: string;
  code: string;
  name: string;
  description: string;
  days: number; // chạy từ hôm nay trong bao nhiêu ngày
  rules: RuleSeed[];
  vouchers: VoucherSeed[];
};

/** Mẫu chương trình: bấm 1 lần là có đủ thông tin và cả 3 phần. */
export const PROGRAM_TEMPLATES: ProgramTemplate[] = [
  {
    label: "Ngày sách Việt Nam",
    code: "KM-NGAYSACH",
    name: "Ngày sách Việt Nam",
    description: "Giảm 15% sách văn học, giảm thêm cho đơn từ 300.000đ và tặng mã NGAYSACH",
    days: 7,
    rules: [
      { scope: "CATEGORY", categories: ["Tiểu thuyết", "Truyện ngắn", "Ngôn tình"], discountType: "PERCENT", discountValue: 15, maxDiscount: 30000 },
      { scope: "ORDER", discountType: "FIXED", discountValue: 30000, minOrderValue: 300000 },
    ],
    vouchers: [
      { code: "NGAYSACH", name: "Mừng ngày sách", discountType: "FIXED", discountValue: 20000, minOrderValue: 150000, usageLimit: 100, perUserLimit: 1 },
    ],
  },
  {
    label: "Mùa tựu trường",
    code: "KM-TUUTRUONG",
    name: "Mùa tựu trường",
    description: "Giảm 10% sách kỹ năng, tâm lý, thiếu nhi; giảm 5% cho đơn từ 250.000đ và tặng mã HOCTAP",
    days: 14,
    rules: [
      { scope: "CATEGORY", categories: ["Kỹ năng sống", "Tâm lý", "Thiếu nhi"], discountType: "PERCENT", discountValue: 10, maxDiscount: 25000 },
      { scope: "ORDER", discountType: "PERCENT", discountValue: 5, maxDiscount: 40000, minOrderValue: 250000 },
    ],
    vouchers: [
      { code: "HOCTAP", name: "Học tập chăm chỉ", discountType: "PERCENT", discountValue: 15, maxDiscount: 50000, minOrderValue: 200000, usageLimit: 200, perUserLimit: 1 },
    ],
  },
  {
    label: "Black Friday",
    code: "KM-BLACKFRIDAY",
    name: "Black Friday",
    description: "Giảm 20% mọi đầu sách, giảm thêm theo 2 mức hóa đơn và tặng mã BF100K",
    days: 3,
    rules: [
      { scope: "ALL", discountType: "PERCENT", discountValue: 20, maxDiscount: 50000 },
      { scope: "ORDER", discountType: "FIXED", discountValue: 50000, minOrderValue: 500000 },
      { scope: "ORDER", discountType: "PERCENT", discountValue: 10, maxDiscount: 150000, minOrderValue: 1000000 },
    ],
    vouchers: [
      { code: "BF100K", name: "Black Friday 100K", discountType: "FIXED", discountValue: 100000, minOrderValue: 800000, usageLimit: 50, perUserLimit: 1 },
    ],
  },
  {
    label: "Flash sale sách bán chạy",
    code: "KM-FLASHSALE",
    name: "Flash sale sách bán chạy",
    description: "Giảm 25.000đ / cuốn cho 3 đầu sách bán chạy, giảm thêm cho đơn từ 200.000đ và tặng mã FLASH20K",
    days: 2,
    rules: [
      { scope: "BOOK", topBooks: 3, discountType: "FIXED", discountValue: 25000 },
      { scope: "ORDER", discountType: "FIXED", discountValue: 15000, minOrderValue: 200000 },
    ],
    vouchers: [
      { code: "FLASH20K", name: "Flash sale 20K", discountType: "FIXED", discountValue: 20000, minOrderValue: 100000, usageLimit: 30, perUserLimit: 1 },
    ],
  },
];

/**
 * Điền mẫu: tìm thể loại theo tên, lấy sách bán chạy nhất; thiếu dữ liệu thì áp dụng cho mọi sách.
 * Mã chương trình đã có thì thêm số (KM-BLACKFRIDAY-2), mã voucher thêm cùng số (BF100K2).
 */
export function buildFromTemplate(
  t: ProgramTemplate,
  ctx: { categories: Category[]; books: Book[]; existingCodes: string[] },
) {
  const taken = new Set(ctx.existingCodes.map((c) => c.toUpperCase()));
  let n = 1;
  while (taken.has(n === 1 ? t.code : `${t.code}-${n}`)) n++;
  const suffix = n === 1 ? "" : String(n);

  const rules: RuleDraft[] = t.rules.map(({ categories, topBooks, maxDiscount, minOrderValue, ...seed }) => {
    const rule: RuleDraft = {
      ...seed,
      maxDiscount: maxDiscount ?? null,
      minOrderValue: minOrderValue ?? 0,
      categoryIds: [],
      categoryNames: [],
      bookIds: [],
    };
    if (seed.scope === "CATEGORY") {
      const wanted = (categories ?? []).map(normalizeText);
      const matched = ctx.categories.filter((c) => wanted.some((w) => normalizeText(c.name).includes(w)));
      rule.categoryIds = matched.map((c) => c.id ?? "");
      rule.categoryNames = matched.map((c) => c.name.trim());
    }
    if (seed.scope === "BOOK") {
      rule.bookIds = ctx.books
        .filter((b) => b.status === 1)
        .sort((a, b) => (b.totalSold ?? 0) - (a.totalSold ?? 0))
        .slice(0, topBooks ?? 3)
        .map((b) => b.id);
    }
    if ((rule.scope === "CATEGORY" && !rule.categoryIds.length) || (rule.scope === "BOOK" && !rule.bookIds.length)) {
      rule.scope = "ALL";
    }
    return rule;
  });

  return {
    info: {
      code: n === 1 ? t.code : `${t.code}-${n}`,
      name: t.name,
      description: t.description,
      startAt: inputDate(0, "00:00"),
      endAt: inputDate(t.days, "23:59"),
      status: 1,
    },
    productRules: rules.filter((r) => r.scope !== "ORDER"),
    orderRules: rules.filter((r) => r.scope === "ORDER"),
    vouchers: t.vouchers.map(
      (v): VoucherDraft => ({
        ...v,
        code: v.code + suffix,
        description: v.description ?? "",
        maxDiscount: v.maxDiscount ?? null,
        usedCount: 0,
      }),
    ),
  };
}

/** Mẫu nhanh cho từng phần khi bấm "+ Thêm". */
export const PRODUCT_PRESETS = [
  { label: "Giảm 10% (tối đa 20.000đ)", discountType: "PERCENT", discountValue: 10, maxDiscount: 20000 },
  { label: "Giảm 20% (tối đa 50.000đ)", discountType: "PERCENT", discountValue: 20, maxDiscount: 50000 },
  { label: "Giảm 15.000đ / cuốn", discountType: "FIXED", discountValue: 15000 },
] as const;

export const ORDER_PRESETS = [
  { label: "Đơn từ 200.000đ giảm 20.000đ", discountType: "FIXED", discountValue: 20000, minOrderValue: 200000 },
  { label: "Đơn từ 500.000đ giảm 50.000đ", discountType: "FIXED", discountValue: 50000, minOrderValue: 500000 },
  { label: "Đơn từ 1.000.000đ giảm 10% (tối đa 150.000đ)", discountType: "PERCENT", discountValue: 10, maxDiscount: 150000, minOrderValue: 1000000 },
] as const;

export const VOUCHER_PRESETS = [
  { label: "Giảm 20.000đ, đơn từ 100.000đ", code: "GIAM20K", name: "Giảm 20K", discountType: "FIXED", discountValue: 20000, minOrderValue: 100000, usageLimit: 100, perUserLimit: 1 },
  { label: "Giảm 10% (tối đa 50.000đ), đơn từ 200.000đ", code: "GIAM10", name: "Giảm 10%", discountType: "PERCENT", discountValue: 10, maxDiscount: 50000, minOrderValue: 200000, usageLimit: 100, perUserLimit: 1 },
  { label: "Giảm 100.000đ, đơn từ 1.000.000đ", code: "GIAM100K", name: "Giảm 100K", discountType: "FIXED", discountValue: 100000, minOrderValue: 1000000, usageLimit: 30, perUserLimit: 1 },
] as const;
