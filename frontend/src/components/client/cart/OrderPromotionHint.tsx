import useGetOrderPromotions from "../../../hooks/client/useGetOrderPromotions";
import type { Promotion } from "../../../types/type";
import { describeDiscount } from "../../../utils/labels";

type Props = {
  /** Tiền hàng sau khuyến mãi sản phẩm. */
  amount: number;
  /** Hiện cả dòng "đã đủ điều kiện" (giỏ hàng chưa trừ khuyến mãi hóa đơn). */
  showApplied?: boolean;
};

// cùng công thức với PromotionService.unitDiscount ở backend
const discountOf = (p: Promotion, amount: number) => {
  const raw = p.discountType === "PERCENT" ? Math.round((amount * p.discountValue) / 100) : p.discountValue;
  const capped = p.maxDiscount ? Math.min(raw, p.maxDiscount) : raw;
  return Math.max(0, Math.min(capped, amount));
};

function OrderPromotionHint({ amount, showApplied = false }: Props) {
  const promotions = useGetOrderPromotions();
  if (!promotions.length || amount <= 0) return null;

  const eligible = promotions.filter((p) => amount >= (p.minOrderValue ?? 0));
  const applied = eligible.reduce<{ p: Promotion; discount: number } | null>((best, p) => {
    const discount = discountOf(p, amount);
    return discount > (best?.discount ?? 0) ? { p, discount } : best;
  }, null);
  const next = promotions.find(
    (p) => (p.minOrderValue ?? 0) > amount && discountOf(p, p.minOrderValue ?? 0) > (applied?.discount ?? 0),
  );

  if (!next && !(showApplied && applied)) return null;

  return (
    <div className="space-y-1 text-[0.85rem]">
      {showApplied && applied && (
        <p className="text-[#C62028]">
          Đơn hàng được giảm {applied.discount.toLocaleString("vi-VN")}₫ ({applied.p.programName}) khi thanh toán.
        </p>
      )}
      {next && (
        <p className="text-gray-700">
          Mua thêm <b>{((next.minOrderValue ?? 0) - amount).toLocaleString("vi-VN")}₫</b> để được giảm{" "}
          <b>{describeDiscount(next.discountType, next.discountValue, next.maxDiscount)}</b> cho đơn hàng.
        </p>
      )}
    </div>
  );
}

export default OrderPromotionHint;
