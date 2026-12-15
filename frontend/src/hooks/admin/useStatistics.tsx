import axios from "axios";
import useSWR from "swr";

export type GroupBy = "day" | "week" | "month" | "quarter" | "year";

const fetcher = (url: string) => axios.get(url).then((res) => res.data);

// ---------------------------------------------------------------- bảng chéo (hàng x cột + cột TC)

export type PivotRow = { key: string; label: string; values: number[]; total: number };

export type PivotTable = {
  type: string;
  title: string;
  subtitle: string;
  rowHeader: string;
  unit: string;
  columns: string[];
  rows: PivotRow[];
  columnTotals: number[];
  grandTotal: number;
  showTotalRow: boolean;
};

/** GET /api/statistics/table/{type}?query (bảng chéo tính trên danh sách RAM). */
export function useStatisticsTable(type: string, query: string) {
  const { data, error, isLoading } = useSWR<PivotTable>(
    `${import.meta.env.VITE_BACKEND_URL}/api/statistics/table/${type}?${query}`,
    fetcher,
    { revalidateOnFocus: false, shouldRetryOnError: false, keepPreviousData: true },
  );
  return { data, error, isLoading };
}

// ---------------------------------------------------------------- hàng bán chạy

export type TopBookRow = {
  rank: number;
  bookId: string;
  title: string;
  image?: string | null;
  category: string;
  author?: string | null;
  price?: number | null;
  stock?: number | null;
  quantity: number;
  revenue: number;
  orderCount: number;
  share: number;
  previousQuantity: number;
  change: number;
};

export type TopCategoryRow = {
  rank: number;
  name: string;
  quantity: number;
  revenue: number;
  bookCount: number;
  orderCount: number;
  share: number;
  topBook?: string | null;
  previousQuantity: number;
  change: number;
};

export type SalesSummary = {
  quantity: number;
  revenue: number;
  orderCount: number;
  bookCount: number;
};

export type TopBooksResult = {
  period: GroupBy;
  from: string;
  to: string;
  label: string;
  previousFrom: string;
  previousTo: string;
  previousLabel: string;
  deliveredOnly: boolean;
  books: TopBookRow[];
  categories: TopCategoryRow[];
  summary: SalesSummary & { previousQuantity: number; previousRevenue: number };
  cachedAt?: string | null;
};

/** GET /api/statistics/top-books?params - bỏ qua tham số rỗng. */
export function useStatisticsApi<T>(
  path: "top-books",
  params: Record<string, string | number | boolean | undefined | null>,
) {
  const query = new URLSearchParams();
  Object.entries(params).forEach(([k, v]) => {
    if (v !== undefined && v !== null && v !== "") query.set(k, String(v));
  });
  const url = `${import.meta.env.VITE_BACKEND_URL}/api/statistics/${path}?${query.toString()}`;
  const { data, error, isLoading } = useSWR<T>(url, fetcher, {
    revalidateOnFocus: false,
    shouldRetryOnError: false,
    keepPreviousData: true,
  });
  return { data, error, isLoading };
}
