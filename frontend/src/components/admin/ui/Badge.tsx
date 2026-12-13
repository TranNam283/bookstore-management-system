import { memo } from "react";
import { TONE_CLASS, type Tone } from "../../../utils/labels";

type Props = { tone?: Tone; children: React.ReactNode; title?: string };

/** Nhãn trạng thái: chữ in đậm theo màu trạng thái. */
function Badge({ tone = "gray", children, title }: Props) {
  return (
    <span
      title={title}
      className={`inline-flex items-center gap-1 text-[12.5px] font-semibold whitespace-nowrap ${TONE_CLASS[tone]}`}
    >
      {children}
    </span>
  );
}

export default memo(Badge);
