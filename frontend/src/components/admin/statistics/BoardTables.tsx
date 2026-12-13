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
import { formatMoney, formatNumber } from "../../../utils/format";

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

function useTable(type: string, query: string) {
  return useSWR<PivotTable>(`${BACKEND}/api/statistics/table/${type}?${query}`, fetcher, {
    revalidateOnFocus: false,
    keepPreviousData: true,
  });
}

const select = "border border-gray-300 bg-white px-1.5 py-[2px] text-[12.5px] font-normal";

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
 * Top sách bán chạy theo quý của một năm: bảng doanh thu từng quý (xếp hạng theo số cuốn bán) bên
 * trái, biểu đồ cột số cuốn bán từng quý bên phải. Chọn một sách để xem riêng sách đó trên biểu đồ.
 */
export function QuarterlyTopBooksTab() {
  const currentYear = new Date().getFullYear();
  const years = Array.from({ length: currentYear - FIRST_YEAR + 1 }, (_, i) => FIRST_YEAR + i);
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
  const base = { year, by: "quarter", fromYear: FIRST_YEAR, toYear: year, top: TOP_BOOKS };
  const quantityQuery = queryString({ ...base, measure: "quantity" });
  const amountQuery = queryString({ ...base, measure: "amount", rank: "quantity" });
  const quantity = useTable("product", quantityQuery);
  const amount = useTable("product", amountQuery);
  // Ảnh bìa, tác giả, thể loại của sách (cùng khoảng thời gian, chỉ đơn giao thành công)
  const info = useStatisticsApi<TopBooksResult>("top-books", {
    from: `${year}-01-01`,
    to: `${year}-12-31`,
    limit: 30,
    deliveredOnly: true,
  });
  const infoById = new Map((info.data?.books ?? []).map((b) => [b.bookId, b]));

  const noun = "Quý";
  const scope = `năm ${year}`;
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
      {/* Bộ lọc: năm, xuất Excel, chọn sách, ẩn / hiện biểu đồ */}
      <div className="flex flex-wrap items-center gap-2 bg-white border border-gray-300 px-2 py-1.5">
        <label className="flex items-center gap-1">
          Năm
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
