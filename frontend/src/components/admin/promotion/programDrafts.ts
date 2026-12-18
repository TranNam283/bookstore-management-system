import type { Promotion, Voucher } from "../../../types/type";
import { describeDiscount } from "../../../utils/labels";

/** Quy tắc giảm theo sản phẩm (ALL / CATEGORY / BOOK) hoặc theo hóa đơn (ORDER); chưa lưu thì chưa có id. */
export type RuleDraft = {
  id?: string;
  scope: Promotion["scope"];
  discountType: "PERCENT" | "FIXED";
  discountValue: number;
  maxDiscount: number | null;
  minOrderValue: number;
  categoryIds: string[];
  categoryNames: string[];
  bookIds: string[];
};

export type VoucherDraft = {
  id?: string;
  code: string;
  name: string;
  description: string;
  discountType: "PERCENT" | "FIXED";
  discountValue: number;
  maxDiscount: number | null;
  minOrderValue: number;
  usageLimit: number;
  perUserLimit: number;
  usedCount: number;
};

export type PartKind = "product" | "order";

export const ruleFromServer = (p: Promotion): RuleDraft => ({
  id: p.id,
  scope: p.scope,
  discountType: p.discountType,
  discountValue: p.discountValue,
  maxDiscount: p.maxDiscount ?? null,
  minOrderValue: p.minOrderValue ?? 0,
  categoryIds: p.categoryIds,
  categoryNames: p.categoryNames,
  bookIds: p.bookIds,
});

export const voucherFromServer = (v: Voucher): VoucherDraft => ({
  id: v.id,
  code: v.code,
  name: v.name,
  description: v.description ?? "",
  discountType: v.discountType,
  discountValue: v.discountValue,
  maxDiscount: v.maxDiscount ?? null,
  minOrderValue: v.minOrderValue,
  usageLimit: v.usageLimit,
  perUserLimit: v.perUserLimit,
  usedCount: v.usedCount,
});

/** Dữ liệu gửi lên /api/promotion (bỏ trường không dùng theo phạm vi). */
export const rulePayload = (r: RuleDraft) => ({
  scope: r.scope,
  discountType: r.discountType,
  discountValue: r.discountValue,
  maxDiscount: r.discountType === "PERCENT" ? r.maxDiscount : null,
  minOrderValue: r.scope === "ORDER" ? r.minOrderValue : 0,
  categoryIds: r.scope === "CATEGORY" ? r.categoryIds : [],
  bookIds: r.scope === "BOOK" ? r.bookIds : [],
});

export const voucherPayload = (v: VoucherDraft) => ({
  code: v.code,
  name: v.name,
  description: v.description,
  discountType: v.discountType,
  discountValue: v.discountValue,
  maxDiscount: v.discountType === "PERCENT" ? v.maxDiscount : null,
  minOrderValue: v.minOrderValue,
  usageLimit: v.usageLimit,
  perUserLimit: v.perUserLimit,
});

export const money = (v: number) => `${Math.round(v).toLocaleString("vi-VN")}đ`;

/** Mô tả quy tắc, cùng cách viết với PromotionService.describe ở backend. */
export const describeRule = (r: RuleDraft) => {
  const amount = describeDiscount(r.discountType, r.discountValue, r.maxDiscount);
  if (r.scope === "ORDER") return `Đơn từ ${money(r.minOrderValue)} giảm ${amount}`;
  const target =
    r.scope === "CATEGORY"
      ? `thể loại ${r.categoryNames.join(", ")}`
      : r.scope === "BOOK"
        ? `${r.bookIds.length} sách chỉ định`
        : "mọi sách";
  return `Giảm ${amount} / cuốn - ${target}`;
};
