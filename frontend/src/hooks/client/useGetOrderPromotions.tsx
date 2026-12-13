import axios from "axios";
import useSWR from "swr";
import type { Promotion } from "../../types/type";

const fetcher = (url: string) => axios.get<Promotion[]>(url).then((res) => res.data);

/** Các chương trình khuyến mãi theo hóa đơn đang chạy, xếp theo giá trị đơn tối thiểu tăng dần. */
export default function useGetOrderPromotions() {
  const { data } = useSWR(`${import.meta.env.VITE_BACKEND_URL}/api/promotion/active`, fetcher, {
    shouldRetryOnError: false,
    revalidateOnFocus: false,
  });

  return (data ?? [])
    .filter((p) => p.scope === "ORDER")
    .sort((a, b) => (a.minOrderValue ?? 0) - (b.minOrderValue ?? 0));
}
