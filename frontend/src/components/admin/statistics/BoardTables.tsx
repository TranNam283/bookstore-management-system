import { useState } from "react";
import axios from "axios";
import useSWR from "swr";
import toast from "react-hot-toast";
import {
  Bar,
  BarChart,
  CartesianGrid,
  Legend,
  ResponsiveContainer,
  Tooltip,
  XAxis,
  YAxis,
} from "recharts";
import Loading from "../../Loading";
import { downloadReport } from "../../../utils/download";
import { formatMoney, formatNumber, toISODate } from "../../../utils/format";

type PivotRow = { key: string; label: string; values: number[]; total: number };
type PivotTable = {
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
  topByColumn: { column: string; key: string; label: string; value: number }[];
};

const fetcher = (url: string) => axios.get(url).then((r) => r.data);
const BACKEND = import.meta.env.VITE_BACKEND_URL;

const queryString = (params: Record<string, string | number | undefined>) =>
  Object.entries(params)
    .filter(([, v]) => v !== undefined && v !== "")
    .map(([k, v]) => `${k}=${encodeURIComponent(String(v))}`)
    .join("&");

/** Nút xuất báo cáo: Excel (tải về), PDF (mở tab mới để xem / in). */
function ExportButtons({ type, query }: { type: string; query: string }) {
  const run = async (kind: "excel" | "pdf", open = false) => {
    try {
      await downloadReport(`/api/report/statistics/${type}/${kind}?${query}`, { open });
    } catch {
      toast.error("Không xuất được báo cáo");
    }
  };
  const btn = "rounded border border-gray-300 bg-white px-2 py-[2px] text-[12px] font-normal hover:bg-gray-50";
  return (
    <span className="flex gap-1">
      <button type="button" className={btn} onClick={() => run("excel")} title="Ghi bảng ra file .xlsx">
        Xuất Excel
      </button>
      <button type="button" className={btn} onClick={() => run("pdf", true)} title="Mở báo cáo PDF để xem và in">
        Xem &amp; in PDF
      </button>
      <button type="button" className={btn} onClick={() => run("pdf")}>
        Tải PDF
      </button>
    </span>
  );
}

/** Bảng chéo đúng mẫu: hàng x cột, cột TC, dòng TC; ô dẫn đầu từng cột được tô đậm. */
function PivotView({ table, valueFormat = formatNumber }: { table: PivotTable; valueFormat?: (v: number) => string }) {
  const isTop = (column: string, key: string) =>
    table.topByColumn?.some((t) => t.column === column && t.key === key);
  return (
    <div className="overflow-auto">
      <table className="admin-table">
        <thead>
          <tr>
            <th>{table.rowHeader}</th>
            {table.columns.map((c) => (
              <th key={c} className="num">
                {c}
              </th>
            ))}
            <th className="num">TC</th>
          </tr>
        </thead>
        <tbody>
          {table.rows.length === 0 ? (
            <tr>
              <td colSpan={table.columns.length + 2} className="py-4 text-center text-gray-500">
                Không có dữ liệu trong kỳ
              </td>
            </tr>
          ) : (
            table.rows.map((r) => (
              <tr key={r.key}>
                <td className={`wrap max-w-[320px] ${r.key === "profit" ? "font-semibold" : ""}`}>{r.label}</td>
                {r.values.map((v, i) => {
                  const top = isTop(table.columns[i], r.key);
                  return (
                    <td
                      key={i}
                      className={`num ${v < 0 ? "text-red-600" : ""} ${top ? "bg-amber-50 font-bold text-gray-900" : ""}`}
                      title={top ? `Dẫn đầu ${table.columns[i]}` : undefined}
                    >
                      {top && "★ "}
                      {valueFormat(v)}
                    </td>
                  );
                })}
                <td className={`num font-semibold ${r.total < 0 ? "text-red-600" : ""}`}>{valueFormat(r.total)}</td>
              </tr>
            ))
          )}
        </tbody>
        {table.showTotalRow && table.rows.length > 0 && (
          <tfoot>
            <tr>
              <td>TC</td>
              {table.columnTotals.map((v, i) => (
                <td key={i} className="num">
                  {valueFormat(v)}
                </td>
              ))}
              <td className="num">{valueFormat(table.grandTotal)}</td>
            </tr>
          </tfoot>
        )}
      </table>
    </div>
  );
}

function Section({
  title,
  subtitle,
  controls,
  type,
  query,
  exportButtons = true,
  children,
}: {
  title: string;
  subtitle?: string;
  controls?: React.ReactNode;
  type: string;
  query: string;
  exportButtons?: boolean;
  children: React.ReactNode;
}) {
  return (
    <div className="bg-white border border-gray-300">
      <div className="flex flex-wrap items-center gap-2 border-b border-gray-200 bg-[#f7f8fa] px-2 py-1.5">
        <span className="font-semibold">{title}</span>
        {controls}
        {exportButtons && (
          <span className="ml-auto">
            <ExportButtons type={type} query={query} />
          </span>
        )}
      </div>
      {subtitle && <div className="px-2 pt-1 text-[12px] text-gray-500">{subtitle}</div>}
      <div className="p-2">{children}</div>
    </div>
  );
}

function useTable(type: string, query: string) {
  return useSWR<PivotTable>(`${BACKEND}/api/statistics/table/${type}?${query}`, fetcher, {
    revalidateOnFocus: false,
    keepPreviousData: true,
  });
}

const select = "border border-gray-300 bg-white px-1.5 py-[2px] text-[12.5px] font-normal";

/**
 * Các bảng thống kê đúng mẫu trên bảng: a) tổng tiền từ ngày a đến ngày b; b) thu - chi - lợi nhuận
 * theo quý; c) theo nhân viên và năm; d) theo sản phẩm và quý (top quý); tương tự theo khách hàng.
 */
export function BoardTablesTab() {
  const thisYear = new Date().getFullYear();
  const years = Array.from({ length: thisYear - 2023 }, (_, i) => 2024 + i);
  const [year, setYear] = useState(thisYear);
  const [financeBy, setFinanceBy] = useState<"quarter" | "month">("quarter");
  const [fromYear, setFromYear] = useState(2024);
  const [toYear, setToYear] = useState(thisYear);
  const [measure, setMeasure] = useState<"amount" | "quantity">("amount");
  const [productTop, setProductTop] = useState(10);
  const [customerBy, setCustomerBy] = useState<"quarter" | "year">("quarter");
  const [from, setFrom] = useState(`${thisYear}-01-01`);
  const [to, setTo] = useState(toISODate(new Date()));

  const financeQuery = queryString({ year, by: financeBy });
  const staffQuery = queryString({ fromYear, toYear });
  const productQuery = queryString({ year, measure, top: productTop });
  const customerQuery = queryString({ year, by: customerBy, fromYear, toYear, top: 10 });

  const finance = useTable("finance", financeQuery);
  const staff = useTable("staff", staffQuery);
  const product = useTable("product", productQuery);
  const customer = useTable("customer", customerQuery);
  const range = useSWR<{ summary: Record<string, number> }>(
    `${BACKEND}/api/statistics/revenue?from=${from}&to=${to}&groupBy=month`,
    fetcher,
    { revalidateOnFocus: false, keepPreviousData: true },
  );

  const yearSelect = (value: number, onChange: (v: number) => void) => (
    <select className={select} value={value} onChange={(e) => onChange(Number(e.target.value))}>
      {years.map((y) => (
        <option key={y} value={y}>
          {y}
        </option>
      ))}
    </select>
  );

  const loading = <Loading height={40} size={30} color="black" thickness={2} />;

  return (
    <div className="space-y-2">
      <div className="flex flex-wrap items-center gap-2 bg-white border border-gray-300 px-2 py-1.5">
        <span className="font-semibold">Năm thống kê</span>
        {yearSelect(year, setYear)}
        <span className="text-gray-400">|</span>
        <span>Khoảng năm (bảng theo năm)</span>
        {yearSelect(fromYear, setFromYear)} – {yearSelect(toYear, setToYear)}
        <span className="ml-auto text-[12px] text-gray-500">
          Tính trên danh sách RAM (hóa đơn giao thành công, phiếu nhập còn hiệu lực)
        </span>
      </div>

      {/* a) từ ngày a đến ngày b */}
      <div className="flex flex-wrap items-center gap-2 bg-white border border-gray-300 px-2 py-2">
        <span className="font-semibold">a) Tổng tiền hóa đơn từ ngày</span>
        <input type="date" className={select} value={from} max={to} onChange={(e) => setFrom(e.target.value)} />
        <span>đến ngày</span>
        <input type="date" className={select} value={to} min={from} onChange={(e) => setTo(e.target.value)} />
        <span className="text-[13px]">
          = <b className="text-[15px] tabular-nums">{formatMoney(range.data?.summary.revenue)}</b>
          <span className="ml-2 text-gray-600">
            ({formatNumber(range.data?.summary.orderCount)} hóa đơn, {formatNumber(range.data?.summary.totalQuantity)} cuốn)
          </span>
        </span>
      </div>

      <Section
        title={`b) Tổng tiền hóa đơn theo ${financeBy === "month" ? "tháng" : "quý"} – năm ${year}`}
        subtitle="Tổng thu = hóa đơn giao thành công (HĐ); Tổng chi = phiếu nhập hàng (PNH); Lợi nhuận = Thu − Chi"
        type="finance"
        query={financeQuery}
        controls={
          <select className={select} value={financeBy} onChange={(e) => setFinanceBy(e.target.value as "quarter" | "month")}>
            <option value="quarter">Theo quý</option>
            <option value="month">Theo tháng</option>
          </select>
        }
      >
        {finance.data ? <PivotView table={finance.data} /> : loading}
      </Section>

      <Section
        title={`c) Tổng tiền hóa đơn theo nhân viên và năm (${fromYear} – ${toYear})`}
        subtitle="Nhân viên = người xác nhận hóa đơn; ★ = nhân viên dẫn đầu năm"
        type="staff"
        query={staffQuery}
      >
        {staff.data ? <PivotView table={staff.data} /> : loading}
      </Section>

      <Section
        title={`d) Tổng ${measure === "quantity" ? "số cuốn" : "tiền hóa đơn"} theo sản phẩm và quý – năm ${year} (top quý)`}
        subtitle="Sắp theo cột TC giảm dần; ★ = sản phẩm bán chạy nhất từng quý"
        type="product"
        query={productQuery}
        controls={
          <>
            <select className={select} value={measure} onChange={(e) => setMeasure(e.target.value as "amount" | "quantity")}>
              <option value="amount">Tổng tiền</option>
              <option value="quantity">Số cuốn</option>
            </select>
            <select className={select} value={productTop} onChange={(e) => setProductTop(Number(e.target.value))}>
              <option value={5}>Top 5</option>
              <option value={10}>Top 10</option>
              <option value={0}>Tất cả</option>
            </select>
          </>
        }
      >
        {product.data ? (
          <>
            {product.data.topByColumn.length > 0 && (
              <div className="mb-2 flex flex-wrap gap-2 text-[12px]">
                {product.data.topByColumn.map((t) => (
                  <span key={t.column} className="rounded border border-amber-200 bg-amber-50 px-2 py-[1px]">
                    <b>Top {t.column}:</b> {t.label} ({measure === "quantity" ? `${formatNumber(t.value)} cuốn` : formatMoney(t.value)})
                  </span>
                ))}
              </div>
            )}
            <PivotView table={product.data} />
          </>
        ) : (
          loading
        )}
      </Section>

      <Section
        title={`Tương tự: tổng tiền hóa đơn theo khách hàng và ${customerBy === "year" ? `năm (${fromYear} – ${toYear})` : `quý – năm ${year}`}`}
        subtitle="Top 10 khách hàng chi tiêu nhiều nhất, các khách còn lại gộp một dòng"
        type="customer"
        query={customerQuery}
        controls={
          <select className={select} value={customerBy} onChange={(e) => setCustomerBy(e.target.value as "quarter" | "year")}>
            <option value="quarter">Theo quý</option>
            <option value="year">Theo năm</option>
          </select>
        }
      >
        {customer.data ? <PivotView table={customer.data} /> : loading}
      </Section>
    </div>
  );
}

const BOOK_COLORS = [
  "#0ea5e9",
  "#f59e0b",
  "#10b981",
  "#8b5cf6",
  "#ef4444",
  "#06b6d4",
  "#84cc16",
  "#f97316",
  "#ec4899",
  "#64748b",
];

export function QuarterlyTopBooksTab() {
  const currentYear = new Date().getFullYear();
  const [year, setYear] = useState(currentYear);
  const years = Array.from({ length: currentYear - 2023 }, (_, i) => 2024 + i);
  const quantityQuery = queryString({ year, measure: "quantity", top: 10 });
  const revenueQuery = queryString({ year, measure: "amount", top: 0 });
  const quantity = useTable("product", quantityQuery);
  const revenue = useTable("product", revenueQuery);
  const books = (quantity.data?.rows ?? []).filter((row) => row.key !== "__others__").slice(0, 10);
  const revenueByBook = new Map((revenue.data?.rows ?? []).map((row) => [row.key, row.total]));
  const totalQuantity = books.reduce((sum, book) => sum + book.total, 0);
  const totalRevenue = books.reduce((sum, book) => sum + (revenueByBook.get(book.key) ?? 0), 0);
  const chartRows =
    quantity.data?.columns.map((column, quarterIndex) => ({
      quarter: column,
      ...Object.fromEntries(books.map((book, i) => [`book${i}`, book.values[quarterIndex] ?? 0])),
    })) ?? [];
  const query = queryString({ year, measure: "quantity", top: 10 });
  const yearSelect = (
    <select className={select} value={year} onChange={(e) => setYear(Number(e.target.value))}>
      {years.map((value) => (
        <option key={value} value={value}>
          {value}
        </option>
      ))}
    </select>
  );

  if (quantity.error || revenue.error) {
    const error = quantity.error ?? revenue.error;
    return <p className="text-red-600">{error?.response?.data?.message ?? "Không tải được thống kê"}</p>;
  }
  if ((quantity.isLoading && !quantity.data) || (revenue.isLoading && !revenue.data)) {
    return <Loading height={60} size={40} color="black" thickness={2} />;
  }
  if (!quantity.data || !revenue.data) return null;

  return (
    <div className="space-y-2">
      <div className="flex flex-wrap items-center gap-2 bg-white border border-gray-300 px-2 py-1.5">
        <span className="font-semibold">Năm thống kê</span>
        {yearSelect}
        <span className="text-gray-500">Top 10 sách · Đơn giao thành công · Theo số lượng</span>
      </div>

      <div className="flex flex-wrap gap-2">
        {[
          { label: `Tổng số lượng Top 10 · ${year}`, value: `${formatNumber(totalQuantity)} cuốn` },
          { label: `Doanh thu Top 10 · ${year}`, value: formatMoney(totalRevenue) },
          { label: "Sách bán chạy nhất", value: books[0]?.label ?? "Chưa có dữ liệu" },
        ].map((item) => (
          <div key={item.label} className="bg-white border border-gray-300 px-3 py-1.5 min-w-[180px]">
            <div className="text-[11px] text-gray-500">{item.label}</div>
            <div className="text-[15px] font-semibold tabular-nums">{item.value}</div>
          </div>
        ))}
      </div>

      <div className="grid grid-cols-1 gap-2 2xl:grid-cols-[minmax(0,1.1fr)_minmax(0,1fr)]">
        <Section
          title={`Thống kê Top 10 sách bán chạy trong 4 quý của năm ${year}`}
          subtitle="Xếp hạng theo tổng số lượng bán trong năm; ★ đánh dấu sách bán chạy nhất từng quý."
          type="product"
          query={query}
        >
          <div className="overflow-auto">
            <table className="admin-table">
              <thead>
                <tr>
                  <th>Hạng</th>
                  <th>Sách</th>
                  {quantity.data.columns.map((column) => (
                    <th key={column} className="num">
                      {column}
                    </th>
                  ))}
                  <th className="num">Tổng cộng</th>
                </tr>
              </thead>
              <tbody>
                {books.length === 0 ? (
                  <tr>
                    <td colSpan={quantity.data.columns.length + 3} className="py-4 text-center text-gray-500">
                      Không có dữ liệu bán hàng trong năm {year}
                    </td>
                  </tr>
                ) : (
                  books.map((book, index) => (
                    <tr key={book.key}>
                      <td className="num">{index + 1}</td>
                      <td className="wrap max-w-[260px] font-medium">{book.label}</td>
                      {book.values.map((value, quarterIndex) => {
                        const isQuarterLeader = quantity.data?.topByColumn?.some(
                          (top) => top.column === quantity.data?.columns[quarterIndex] && top.key === book.key,
                        );
                        return (
                          <td key={quarterIndex} className={`num ${isQuarterLeader ? "bg-amber-50 font-bold" : ""}`}>
                            {isQuarterLeader && <span aria-label="Bán chạy nhất quý">★ </span>}
                            {formatNumber(value)}
                          </td>
                        );
                      })}
                      <td className="num font-semibold">{formatNumber(book.total)}</td>
                    </tr>
                  ))
                )}
              </tbody>
              {books.length > 0 && (
                <tfoot>
                  <tr>
                    <td colSpan={2}>Tổng Top 10</td>
                    {quantity.data.columns.map((_, quarterIndex) => (
                      <td key={quarterIndex} className="num">
                        {formatNumber(books.reduce((sum, book) => sum + (book.values[quarterIndex] ?? 0), 0))}
                      </td>
                    ))}
                    <td className="num">{formatNumber(totalQuantity)}</td>
                  </tr>
                </tfoot>
              )}
            </table>
          </div>
        </Section>

        <Section
          title={`Số lượng bán theo quý – năm ${year}`}
          subtitle="So sánh số cuốn bán ra của từng sách trong Top 10 ở cả bốn quý."
          type="product"
          query={query}
          exportButtons={false}
        >
          {books.length === 0 ? (
            <p className="py-6 text-center text-gray-500">Không có dữ liệu bán hàng trong năm {year}</p>
          ) : (
            <div className="h-[420px]">
              <ResponsiveContainer width="100%" height="100%">
                <BarChart data={chartRows} margin={{ top: 8, right: 12, left: 0, bottom: 8 }}>
                  <CartesianGrid stroke="#e5e7eb" vertical={false} />
                  <XAxis dataKey="quarter" tick={{ fontSize: 12, fill: "#52514e" }} />
                  <YAxis allowDecimals={false} tick={{ fontSize: 11, fill: "#52514e" }} width={42} />
                  <Tooltip formatter={(value) => `${formatNumber(Number(value))} cuốn`} />
                  <Legend wrapperStyle={{ fontSize: 10 }} />
                  {books.map((book, index) => (
                    <Bar
                      key={book.key}
                      dataKey={`book${index}`}
                      name={book.label}
                      fill={BOOK_COLORS[index % BOOK_COLORS.length]}
                      radius={[3, 3, 0, 0]}
                      maxBarSize={24}
                    />
                  ))}
                </BarChart>
              </ResponsiveContainer>
            </div>
          )}
        </Section>
      </div>
    </div>
  );
}
