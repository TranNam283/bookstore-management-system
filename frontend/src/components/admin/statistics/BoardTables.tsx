import { useState } from "react";
import axios from "axios";
import useSWR from "swr";
import toast from "react-hot-toast";
import { Bar, BarChart, CartesianGrid, ResponsiveContainer, Tooltip, XAxis, YAxis } from "recharts";
import { RiFileExcel2Line } from "react-icons/ri";
import { LuEye, LuEyeOff } from "react-icons/lu";
import { Link } from "react-router-dom";
import Loading from "../../Loading";
import { useStatisticsApi, type TopBooksResult } from "../../../hooks/admin/useStatistics";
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
  controls,
  type,
  query,
  exportButtons = true,
  children,
}: {
  title: string;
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
 * Thống kê tổng hợp: tổng tiền trong khoảng ngày; thu - chi - lợi nhuận theo quý; theo nhân viên và
 * năm; theo sản phẩm và quý; theo khách hàng.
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
      </div>

      {/* Tổng tiền hóa đơn trong khoảng ngày */}
      <div className="flex flex-wrap items-center gap-2 bg-white border border-gray-300 px-2 py-2">
        <span className="font-semibold">Tổng tiền hóa đơn từ ngày</span>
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
        title={`Tổng tiền hóa đơn theo ${financeBy === "month" ? "tháng" : "quý"} – năm ${year}`}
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
        title={`Tổng tiền hóa đơn theo nhân viên và năm (${fromYear} – ${toYear})`}
        type="staff"
        query={staffQuery}
      >
        {staff.data ? <PivotView table={staff.data} /> : loading}
      </Section>

      <Section
        title={`Tổng ${measure === "quantity" ? "số cuốn" : "tiền hóa đơn"} theo sản phẩm và quý – năm ${year}`}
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
        title={`Tổng tiền hóa đơn theo khách hàng và ${customerBy === "year" ? `năm (${fromYear} – ${toYear})` : `quý – năm ${year}`}`}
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

/** Số sách trong bảng xếp hạng bán chạy. */
const TOP_BOOKS = 5;
/** Năm đầu tiên được chọn, cũng là năm bắt đầu khi xem theo năm. */
const FIRST_YEAR = 2024;

type Period = "month" | "quarter" | "year";
const PERIODS: { value: Period; label: string }[] = [
  { value: "month", label: "Tháng" },
  { value: "quarter", label: "Quý" },
  { value: "year", label: "Năm" },
];

const SHOW_CHART_KEY = "admin.topBooks.showChart";

const shorten = (text: string, max: number) => (text.length > max ? `${text.slice(0, max - 1)}…` : text);

/** Khung giống bảng "Sách bán chạy": viền xám, thanh tiêu đề xám nhạt. */
function Panel({ title, right, children }: { title: React.ReactNode; right?: React.ReactNode; children: React.ReactNode }) {
  return (
    <div className="min-w-0 bg-white border border-gray-300">
      <div className="flex flex-wrap items-center justify-between gap-2 border-b border-gray-200 bg-[#f7f8fa] px-2 py-1.5">
        <span className="font-semibold">{title}</span>
        {right}
      </div>
      <div className="p-2">{children}</div>
    </div>
  );
}

/** Huy hiệu hạng: top 3 nền đỏ, còn lại nền xám. */
function Rank({ rank }: { rank: number }) {
  return (
    <span
      className={`inline-flex h-5 min-w-5 items-center justify-center rounded-full px-1 text-[11.5px] font-semibold tabular-nums ${
        rank <= 3 ? "bg-[#C62028] text-white" : "bg-gray-100 text-gray-600"
      }`}
    >
      {rank}
    </span>
  );
}

/**
 * Top sách bán chạy theo tháng / quý / năm: bảng doanh thu từng kỳ (xếp hạng theo số cuốn bán) bên
 * trái, biểu đồ cột số cuốn bán từng kỳ bên phải. Chọn một sách để xem riêng sách đó trên biểu đồ.
 */
export function QuarterlyTopBooksTab() {
  const currentYear = new Date().getFullYear();
  const years = Array.from({ length: currentYear - FIRST_YEAR + 1 }, (_, i) => FIRST_YEAR + i);
  const [period, setPeriod] = useState<Period>("quarter");
  const [year, setYear] = useState(currentYear);
  const [selected, setSelected] = useState("all");
  const [exporting, setExporting] = useState(false);
  // Ẩn / hiện khung biểu đồ số lượng bán (nhớ lựa chọn cho lần sau)
  const [showChart, setShowChart] = useState(() => localStorage.getItem(SHOW_CHART_KEY) !== "0");
  const changeShowChart = (value: boolean) => {
    setShowChart(value);
    localStorage.setItem(SHOW_CHART_KEY, value ? "1" : "0");
  };

  // Hai bảng cùng thứ hạng (theo số cuốn bán): một bảng số cuốn cho biểu đồ, một bảng tiền cho bảng bên trái
  const base = { year, by: period, fromYear: FIRST_YEAR, toYear: year, top: TOP_BOOKS };
  const quantityQuery = queryString({ ...base, measure: "quantity" });
  const amountQuery = queryString({ ...base, measure: "amount", rank: "quantity" });
  const quantity = useTable("product", quantityQuery);
  const amount = useTable("product", amountQuery);
  // Ảnh bìa, tác giả, thể loại của sách (cùng khoảng thời gian, chỉ đơn giao thành công)
  const info = useStatisticsApi<TopBooksResult>("top-books", {
    from: `${period === "year" ? FIRST_YEAR : year}-01-01`,
    to: `${year}-12-31`,
    limit: 30,
    deliveredOnly: true,
  });
  const infoById = new Map((info.data?.books ?? []).map((b) => [b.bookId, b]));

  const noun = PERIODS.find((p) => p.value === period)?.label ?? "Quý";
  const scope = period === "year" ? `${FIRST_YEAR} – ${year}` : `năm ${year}`;
  const columns = amount.data?.columns ?? [];
  const quantityByKey = new Map((quantity.data?.rows ?? []).map((row) => [row.key, row]));
  const series = (amount.data?.rows ?? [])
    .filter((row) => row.key !== "__others__")
    .map((book, index) => ({
      book,
      dataKey: `b${index}`,
      color: BOOK_COLORS[index % BOOK_COLORS.length],
      sold: quantityByKey.get(book.key),
      info: infoById.get(book.key),
    }));
  const active = series.find((s) => s.book.key === selected);
  const shown = active ? [active] : series;
  const totalQuantity = shown.reduce((sum, s) => sum + (s.sold?.total ?? 0), 0);
  const totalRevenue = shown.reduce((sum, s) => sum + s.book.total, 0);
  const chartRows = columns.map((column, c) => ({
    column,
    ...Object.fromEntries(shown.map((s) => [s.dataKey, s.sold?.values[c] ?? 0])),
  }));
  const toggle = (key: string) => {
    setSelected((current) => (current === key ? "all" : key));
    if (!showChart) changeShowChart(true);
  };
  const empty = series.length === 0;

  const exportExcel = async () => {
    setExporting(true);
    try {
      await downloadReport(`/api/report/statistics/product/excel?${amountQuery}`);
    } catch {
      toast.error("Không xuất được báo cáo");
    } finally {
      setExporting(false);
    }
  };

  if (quantity.error || amount.error) {
    const error = quantity.error ?? amount.error;
    return <p className="text-red-600">{error?.response?.data?.message ?? "Không tải được thống kê"}</p>;
  }
  if (!quantity.data || !amount.data) {
    return <Loading height={60} size={40} color="black" thickness={2} />;
  }

  const btn = "inline-flex items-center gap-1 border px-2 py-[2px] text-[12.5px]";

  return (
    <div className="space-y-2">
      {/* Bộ lọc: Tháng / Quý / Năm, năm, xuất Excel, chọn sách, ẩn / hiện biểu đồ */}
      <div className="flex flex-wrap items-center gap-2 bg-white border border-gray-300 px-2 py-1.5">
        <span className="font-semibold">Thống kê theo</span>
        <div className="flex">
          {PERIODS.map((p, i) => (
            <button
              key={p.value}
              type="button"
              aria-pressed={period === p.value}
              onClick={() => setPeriod(p.value)}
              className={`border border-gray-300 px-2.5 py-[2px] ${i > 0 ? "-ml-px" : ""} ${
                period === p.value ? "relative z-[1] border-[#C62028] bg-[#C62028] text-white" : "bg-white hover:bg-gray-50"
              }`}
            >
              {p.label}
            </button>
          ))}
        </div>
        <label className="flex items-center gap-1">
          {period === "year" ? "Đến năm" : "Năm"}
          <select className={select} value={year} onChange={(e) => setYear(Number(e.target.value))}>
            {years.map((value) => (
              <option key={value} value={value}>
                {value}
              </option>
            ))}
          </select>
        </label>
        <span className="text-gray-400">|</span>
        <label className="flex items-center gap-1">
          Sách
          <select
            className={`${select} max-w-[240px]`}
            value={active ? selected : "all"}
            onChange={(e) => setSelected(e.target.value)}
            aria-label="Sách hiển thị trên biểu đồ"
          >
            <option value="all">Tất cả</option>
            {series.map((s, i) => (
              <option key={s.book.key} value={s.book.key}>
                {i + 1}. {shorten(s.book.label, 40)}
              </option>
            ))}
          </select>
        </label>
        <span className="ml-auto flex items-center gap-1">
          <button
            type="button"
            onClick={exportExcel}
            disabled={exporting || empty}
            className={`${btn} border-[#15803d] bg-[#16a34a] font-semibold text-white hover:bg-[#15803d] disabled:cursor-not-allowed disabled:opacity-60`}
          >
            <RiFileExcel2Line size={14} />
            {exporting ? "Đang xuất..." : "Xuất Excel"}
          </button>
          <button
            type="button"
            onClick={() => changeShowChart(!showChart)}
            aria-pressed={showChart}
            className={`${btn} border-gray-300 bg-white hover:bg-gray-50`}
          >
            {showChart ? <LuEyeOff size={14} /> : <LuEye size={14} />}
            {showChart ? "Ẩn" : "Hiện"} số lượng bán theo {noun.toLowerCase()}
          </button>
        </span>
      </div>

      <div className={`grid grid-cols-1 gap-2 ${showChart ? "2xl:grid-cols-[minmax(0,1.15fr)_minmax(0,1fr)]" : ""}`}>
        <Panel
          title={`Sách bán chạy theo ${noun.toLowerCase()} – ${scope}`}
        >
          <div className="overflow-auto">
            <table className="admin-table">
              <thead>
                <tr>
                  <th>Hạng</th>
                  <th>Sách</th>
                  {columns.map((column) => (
                    <th key={column} className="num">
                      {column}
                    </th>
                  ))}
                  <th className="num">Tổng cộng</th>
                </tr>
              </thead>
              <tbody>
                {empty ? (
                  <tr>
                    <td colSpan={columns.length + 3} className="py-6 text-center text-gray-500">
                      Không có dữ liệu bán hàng trong {scope}
                    </td>
                  </tr>
                ) : (
                  series.map((s, i) => {
                    const isActive = active === s;
                    return (
                      <tr key={s.book.key} className={isActive ? "is-selected" : ""}>
                        <td>
                          <Rank rank={i + 1} />
                        </td>
                        <td className="wrap">
                          <div className="flex min-w-[230px] items-center gap-2">
                            <div className="h-9 w-7 shrink-0 overflow-hidden bg-gray-50">
                              {s.info?.image && (
                                <img
                                  src={`${BACKEND}${s.info.image}`}
                                  alt=""
                                  loading="lazy"
                                  className="h-full w-full object-contain"
                                />
                              )}
                            </div>
                            <div className="min-w-0">
                              <Link
                                to={`/admin/edit-book/${s.book.key}`}
                                className="font-medium text-gray-900 hover:underline"
                                title={s.book.label}
                              >
                                {s.book.label}
                              </Link>
                              <div className="text-[11.5px] text-gray-500">
                                {s.info?.author && <>{s.info.author} · </>}
                                Đã bán: <b className="font-semibold text-gray-700">{formatNumber(s.sold?.total)}</b> ·{" "}
                                <button
                                  type="button"
                                  onClick={() => toggle(s.book.key)}
                                  className="text-blue-700 hover:underline"
                                >
                                  {isActive ? "Xem tất cả" : "Xem biểu đồ"}
                                </button>
                              </div>
                            </div>
                          </div>
                        </td>
                        {s.book.values.map((value, c) => (
                          <td key={c} className="num">
                            {formatNumber(value)}
                          </td>
                        ))}
                        <td className="num font-semibold">{formatNumber(s.book.total)}</td>
                      </tr>
                    );
                  })
                )}
              </tbody>
            </table>
          </div>
          <p className="mt-1 text-[11.5px] text-gray-500">Đơn vị: đồng</p>
        </Panel>

        {showChart && (
          <Panel
            title={`Số lượng bán theo ${noun.toLowerCase()} – ${scope}`}
            right={
              <span className="max-w-[320px] truncate text-[12px] font-semibold text-[#C62028]" title={active?.book.label}>
                {active ? active.book.label : `Tất cả sách trong Top ${TOP_BOOKS}`}
              </span>
            }
          >
            <div className="flex flex-wrap gap-2">
              <div className="min-w-[150px] border border-gray-300 bg-white px-3 py-1.5">
                <div className="text-[11px] text-gray-500">Tổng số lượng</div>
                <div className="text-[15px] font-bold tabular-nums text-[#184f95]">{formatNumber(totalQuantity)} cuốn</div>
              </div>
              <div className="min-w-[150px] border border-gray-300 bg-white px-3 py-1.5">
                <div className="text-[11px] text-gray-500">{active ? "Doanh thu" : `Doanh thu Top ${TOP_BOOKS}`}</div>
                <div className="text-[15px] font-bold tabular-nums text-[#C62028]">{formatMoney(totalRevenue)}</div>
              </div>
            </div>

            {empty ? (
              <p className="py-12 text-center text-gray-500">Không có dữ liệu bán hàng trong {scope}</p>
            ) : (
              <>
                <div className="mt-2 h-[300px]">
                  <ResponsiveContainer width="100%" height="100%">
                    <BarChart data={chartRows} margin={{ top: 8, right: 8, left: 0, bottom: 0 }} barGap={2} barCategoryGap="16%">
                      <CartesianGrid stroke="#e5e7eb" vertical={false} />
                      <XAxis dataKey="column" tick={{ fontSize: 12, fill: "#52514e" }} />
                      <YAxis allowDecimals={false} tick={{ fontSize: 11, fill: "#52514e" }} width={40} />
                      <Tooltip
                        cursor={{ fill: "rgba(42,120,214,0.08)" }}
                        formatter={(value, name) => [`${formatNumber(Number(value))} cuốn`, shorten(String(name), 36)]}
                      />
                      {shown.map((s) => (
                        <Bar
                          key={s.dataKey}
                          dataKey={s.dataKey}
                          name={s.book.label}
                          fill={s.color}
                          maxBarSize={active ? 56 : 18}
                        />
                      ))}
                    </BarChart>
                  </ResponsiveContainer>
                </div>

                {/* Chú thích: bấm vào một sách để xem riêng sách đó, bấm lại để xem tất cả */}
                <div className="mt-2 flex flex-wrap justify-center gap-x-4 gap-y-1">
                  {series.map((s) => (
                    <button
                      key={s.dataKey}
                      type="button"
                      title={s.book.label}
                      onClick={() => toggle(s.book.key)}
                      className={`flex items-center gap-1.5 text-[12px] text-gray-700 hover:underline ${
                        active && active !== s ? "opacity-40" : ""
                      }`}
                    >
                      <span className="h-2.5 w-2.5 shrink-0" style={{ backgroundColor: s.color }} />
                      <span className="max-w-[170px] truncate">{s.book.label}</span>
                    </button>
                  ))}
                </div>
              </>
            )}
            <p className="mt-2 text-center text-[11.5px] text-gray-500">Số cuốn bán ra · {scope}</p>
          </Panel>
        )}
      </div>
    </div>
  );
}
