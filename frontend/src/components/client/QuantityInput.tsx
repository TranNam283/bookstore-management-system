import { useEffect, useState } from "react";
import toast from "react-hot-toast";
import { HiOutlineMinusSmall, HiOutlinePlusSmall } from "react-icons/hi2";

type Props = {
  value: number;
  /** Số lượng tối đa được mua (tồn kho và giới hạn mỗi đơn). */
  max: number;
  onChange: (quantity: number) => void;
  disabled?: boolean;
  size?: "md" | "sm";
};

/**
 * Ô số lượng: bấm -/+ hoặc gõ thẳng số lượng. Gõ xong (rời ô hoặc Enter) mới kiểm tra:
 * nhỏ hơn 1 hoặc để trống thì trả lại số cũ, lớn hơn mức tối đa thì lấy mức tối đa.
 */
function QuantityInput({ value, max, onChange, disabled = false, size = "md" }: Props) {
  const [draft, setDraft] = useState(String(value));
  const limit = Math.max(1, max);

  useEffect(() => setDraft(String(value)), [value]);

  const commit = () => {
    const typed = Number.parseInt(draft, 10);
    if (Number.isNaN(typed) || typed < 1) {
      setDraft(String(value));
      return;
    }
    let next = typed;
    if (typed > limit) {
      toast.error(`Cuốn sách này bạn chỉ có thể mua tối đa ${limit}`);
      next = limit;
    }
    setDraft(String(next));
    if (next !== value) onChange(next);
  };

  const sm = size === "sm";
  const button = sm
    ? "flex h-7 w-7 items-center justify-center border border-gray-300 bg-[#F7F7F7] outline-none disabled:opacity-50"
    : "h-11 p-3 outline-none disabled:opacity-40";

  return (
    <div className={sm ? "flex items-center gap-1" : "flex max-w-[9rem] items-center justify-between rounded-sm border border-gray-300"}>
      <button
        type="button"
        data-testid="btn-decrement"
        aria-label="Giảm số lượng"
        onClick={() => onChange(value - 1)}
        disabled={disabled || value <= 1}
        className={button}
      >
        <HiOutlineMinusSmall size={sm ? 20 : 22} />
      </button>
      <input
        type="text"
        inputMode="numeric"
        name="quantity"
        aria-label="Số lượng"
        data-testid="input-quantity"
        value={draft}
        disabled={disabled}
        onChange={(e) => setDraft(e.target.value.replace(/\D/g, "").slice(0, 4))}
        onBlur={commit}
        onKeyDown={(e) => {
          if (e.key === "Enter") {
            e.preventDefault();
            commit();
          }
        }}
        onFocus={(e) => e.target.select()}
        className={
          sm
            ? "h-7 w-10 border border-gray-300 text-center font-medium outline-none focus:border-[#C62028]"
            : "h-11 w-12 text-center font-medium text-black outline-none"
        }
      />
      <button
        type="button"
        data-testid="btn-increment"
        aria-label="Tăng số lượng"
        onClick={() => onChange(value + 1)}
        disabled={disabled || value >= limit}
        className={button}
      >
        <HiOutlinePlusSmall size={sm ? 20 : 22} />
      </button>
    </div>
  );
}

export default QuantityInput;
