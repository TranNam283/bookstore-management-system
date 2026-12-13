import { useState } from "react";
import toast from "react-hot-toast";
import { useSearchParams } from "react-router-dom";
import {
  Bar,
  BarChart,
  CartesianGrid,
  Cell,
  ComposedChart,
  Legend,
  Line,
  ResponsiveContainer,
  Tooltip,
  XAxis,
  YAxis,
} from "recharts";
import { useStatisticsTable } from "../../../hooks/admin/useStatistics";
import { downloadReport } from "../../../utils/download";
import Loading from "../../Loading";
import { QuarterlyTopBooksTab } from "./BoardTables";
import { CustomerTableTab, ProductTableTab, StaffTableTab } from "./PivotTabs";
import { formatMoney, formatNumber, formatShortMoney, toISODate } from "../../../utils/format";

// Bảng màu phân loại (thứ tự cố định, đã kiểm định cho người mù màu)
const SERIES = { revenue: "#2a78d6", cost: "#eb6834", profit: "#1baf7a" };
const GRID = "#e5e7eb";
const AXIS = "#52514e";

// Vào trang thống kê sẽ mở ngay tab đầu tiên (Top 5 sách bán chạy)
const TABS = [
  { key: "quarterlyTop", label: "Top 5 sách bán chạy" },
  { key: "revenue", label: "Tổng tiền hóa đơn theo thời gian" },
  { key: "staff", label: "Tổng tiền hóa đơn theo nhân viên" },
  { key: "customer", label: "Tổng tiền hóa đơn theo khách hàng" },
  { key: "product", label: "Tổng tiền hóa đơn theo sản phẩm" },
] as const;

const selectClass = "border border-gray-300 bg-white px-1.5 py-[2px] text-[12.5px]";

const moneyTooltip = (value: unknown) => formatMoney(Number(value));

function Statistics() {
  const [searchParams, setSearchParams] = useSearchParams();
  // "profit" là tên cũ của tab tổng tiền hóa đơn (thu – chi – lợi nhuận)
  const tabParam = searchParams.get("tab") === "profit" ? "revenue" : searchParams.get("tab");
  const tab = TABS.find((t) => t.key === tabParam)?.key ?? TABS[0].key;
  const setParam = (key: string, value: string) => {
    const params = new URLSearchParams(searchParams.toString());
    params.set(key, value);
    setSearchParams(params, { replace: true });
  };

  return (
    <div className="bg-[#f1f4f9] p-2 space-y-2 text-[13px]">
      <div className="flex flex-wrap items-center gap-1">
        <h2 className="text-[15px] font-semibold text-gray-700 mr-3">Báo cáo thống kê</h2>
        {TABS.map((t) => (
          <button
            key={t.key}
            type="button"
            onClick={() => setParam("tab", t.key)}
            className={`px-3 py-[4px] border ${
              tab === t.key ? "bg-[#C62028] text-white border-[#C62028]" : "bg-white border-gray-300 hover:bg-gray-50"
            }`}
          >
            {t.label}
          </button>
        ))}
      </div>

      {tab === "quarterlyTop" && <QuarterlyTopBooksTab />}
      {tab === "revenue" && <InvoiceTotalTab />}
      {tab === "staff" && <StaffTableTab />}
      {tab === "customer" && <CustomerTableTab />}
      {tab === "product" && <ProductTableTab />}
    </div>
  );
}

function Panel({ title, right, children }: { title: string; right?: React.ReactNode; children: React.ReactNode }) {
  return (
    <div className="bg-white border border-gray-300 min-w-0">
      <div className="flex flex-wrap items-center justify-between gap-2 px-2 py-1.5 border-b border-gray-200 bg-[#f7f8fa]">
        <span className="font-semibold">{title}</span>
        {right}
      </div>
      <div className="p-2">{children}</div>
    </div>
  );
}

const formatDay = (iso: string) => iso.split("-").reverse().join("/");

type FinanceBy = "range" | "month" | "quarter" | "year";
const FINANCE_BY: { value: FinanceBy; label: string }[] = [
  { value: "range", label: "Theo khoảng thời gian" },
  { value: "month", label: "Tháng" },
  { value: "quarter", label: "Quý" },
  { value: "year", label: "Năm" },
];
/** Năm đầu tiên có thể chọn trong bảng tổng tiền hóa đơn. */
const FIRST_YEAR = 2024;
/** Bảng có tối đa ngần này cột thời gian thì đặt cạnh biểu đồ; nhiều hơn thì biểu đồ xuống dưới. */
const SIDE_BY_SIDE_MAX_COLUMNS = 6;

/** "Q1" -> "Quý 1", "T3/2026" -> "Tháng 3/2026"; ngày ("05/03") và năm ("2026") giữ nguyên. */
const columnLabel = (column: string) => column.replace(/^Q(\d)/, "Quý $1").replace(/^T(\d{1,2})/, "Tháng $1");

/**
 * Tổng tiền hóa đơn theo mẫu của giảng viên: thời gian nằm ngang (khoảng thời gian từ ngày A đến
 * ngày B, tháng / quý của một năm, hoặc các năm), cột Tổng cộng; hàng Tổng thu (hóa đơn giao thành
 * công), Tổng chi (phiếu nhập còn hiệu lực), Lợi nhuận = thu − chi; kèm biểu đồ.
 */
function InvoiceTotalTab() {
  const today = toISODate(new Date());
  const thisYear = new Date().getFullYear();
  const years = Array.from({ length: thisYear - FIRST_YEAR + 1 }, (_, i) => FIRST_YEAR + i);
  const [by, setBy] = useState<FinanceBy>("quarter");
  const [year, setYear] = useState(thisYear);
  const [fromYear, setFromYear] = useState(Math.max(FIRST_YEAR, thisYear - 2));
  const [toYear, setToYear] = useState(thisYear);
  const [fromDate, setFromDate] = useState(`${thisYear}-01-01`);
  const [toDate, setToDate] = useState(today);

  const params: Record<string, string> =
    by === "range"
      ? { by, fromDate, toDate }
      : by === "year"
        ? { by, fromYear: String(fromYear), toYear: String(toYear) }
        : { by, year: String(year) };
  const query = new URLSearchParams(params).toString();
  const { data: table, isLoading, error } = useStatisticsTable("finance", query);

  const exportReport = (kind: "excel" | "pdf", open = false) =>
    downloadReport(`/api/report/statistics/finance/${kind}?${query}`, { open }).catch(() =>
      toast.error("Không xuất được báo cáo"),
    );

  const yearSelect = (value: number, onChange: (v: number) => void, min = FIRST_YEAR, max = thisYear) => (
    <select value={value} onChange={(e) => onChange(Number(e.target.value))} className={selectClass}>
      {years
        .filter((y) => y >= min && y <= max)
        .map((y) => (
          <option key={y} value={y}>
            {y}
          </option>
        ))}
    </select>
  );

  const period =
    by === "range"
      ? `từ ${formatDay(fromDate)} đến ${formatDay(toDate)}`
      : by === "year"
        ? `theo năm (${fromYear} – ${toYear})`
        : `theo ${by === "month" ? "tháng" : "quý"} – năm ${year}`;

  const rowOf = (key: string) => table?.rows.find((r) => r.key === key);
  const chartRows = (table?.columns ?? []).map((column, i) => ({
    column,
    revenue: rowOf("revenue")?.values[i] ?? 0,
    importCost: rowOf("cost")?.values[i] ?? 0,
    profit: rowOf("profit")?.values[i] ?? 0,
  }));
  // theo khoảng thời gian: chỉ có ba con số tổng -> ba cột tổng thu / tổng chi / lợi nhuận
  const totalBars = (table?.rows ?? []).map((r) => ({
    key: r.key,
    label: r.label,
    value: r.total,
    fill: r.key === "cost" ? SERIES.cost : r.key === "profit" ? SERIES.profit : SERIES.revenue,
  }));
  const btn ="rounded border border-gray-300 bg-white px-2 py-[2px] text-[12px] font-normal hover:bg-gray-50";

  return (
    <div className="space-y-2">
      <div className="flex flex-wrap items-center gap-2 bg-white border border-gray-300 px-2 py-1.5">
        <span className="font-semibold">Thống kê</span>
        <div className="flex">
          {FINANCE_BY.map((p, i) => (
            <button
              key={p.value}
              type="button"
              aria-pressed={by === p.value}
              onClick={() => setBy(p.value)}
              className={`border border-gray-300 px-2.5 py-[2px] ${i > 0 ? "-ml-px" : ""} ${
                by === p.value ? "relative z-[1] border-[#C62028] bg-[#C62028] text-white" : "bg-white hover:bg-gray-50"
              }`}
            >
              {p.label}
            </button>
          ))}
        </div>
        {by === "range" ? (
          <>
            <label className="flex items-center gap-1">
              Từ ngày
              <input
                type="date"
                value={fromDate}
                max={toDate}
                onChange={(e) => e.target.value && setFromDate(e.target.value)}
                className={selectClass}
              />
            </label>
            <label className="flex items-center gap-1">
              đến ngày
              <input
                type="date"
                value={toDate}
                min={fromDate}
                onChange={(e) => e.target.value && setToDate(e.target.value)}
                className={selectClass}
              />
            </label>
          </>
        ) : by === "year" ? (
          <label className="flex items-center gap-1">
            Từ năm {yearSelect(fromYear, setFromYear, FIRST_YEAR, toYear)} đến năm{" "}
            {yearSelect(toYear, setToYear, fromYear, thisYear)}
          </label>
        ) : (
          <label className="flex items-center gap-1">Năm {yearSelect(year, setYear)}</label>
        )}
      </div>

      {error ? (
        <p className="text-red-600">{error?.response?.data?.message ?? "Không tải được thống kê"}</p>
      ) : isLoading && !table ? (
        <Loading height={60} size={40} color="black" thickness={2} />
      ) : table ? (
        // ít cột: bảng một nửa, biểu đồ một nửa; nhiều cột (12 tháng...): bảng đủ rộng, biểu đồ bên dưới
        <div className={`grid grid-cols-1 gap-2 ${table.columns.length <= SIDE_BY_SIDE_MAX_COLUMNS ? "lg:grid-cols-2" : ""}`}>
          <Panel
            title={`Tổng thu – tổng chi – lợi nhuận ${period}`}
            right={
              <span className="flex gap-1">
                <button type="button" className={btn} onClick={() => exportReport("excel")}>
                  Xuất Excel
                </button>
                <button type="button" className={btn} onClick={() => exportReport("pdf", true)} title="Mở báo cáo PDF để xem và in">
                  Xem &amp; in PDF
                </button>
                <button type="button" className={btn} onClick={() => exportReport("pdf")}>
                  Tải PDF
                </button>
              </span>
            }
          >
            <div className="overflow-auto">
              <table className="admin-table finance-table">
                <thead>
                  <tr>
                    <th>{table.rowHeader}</th>
                    {table.columns.map((c) => (
                      <th key={c} className="num">
                        {columnLabel(c)}
                      </th>
                    ))}
                    <th className="num">{table.columns.length > 0 ? "Tổng cộng" : "Số tiền"}</th>
                  </tr>
                </thead>
                <tbody>
                  {table.rows.map((r) => {
                    const isProfit = r.key === "profit";
                    return (
                      <tr key={r.key} className={isProfit ? "font-semibold" : ""}>
                        <td>{r.label}</td>
                        {r.values.map((v, i) => (
                          <td key={i} className={`num ${v < 0 ? "text-red-600" : ""}`}>
                            {formatNumber(v)}
                          </td>
                        ))}
                        <td className={`num font-bold ${r.total < 0 ? "text-red-600" : ""}`}>{formatNumber(r.total)}</td>
                      </tr>
                    );
                  })}
                </tbody>
              </table>
            </div>
          </Panel>
          <Panel title="Biểu đồ thu – chi – lợi nhuận">
            <div className="h-[300px]">
              <ResponsiveContainer width="100%" height="100%">
                {table.columns.length === 0 ? (
                  <BarChart data={totalBars} margin={{ top: 8, right: 8, left: 4, bottom: 4 }}>
                    <CartesianGrid stroke={GRID} vertical={false} />
                    <XAxis dataKey="label" tick={{ fontSize: 12, fill: AXIS }} />
                    <YAxis tickFormatter={formatShortMoney} tick={{ fontSize: 11, fill: AXIS }} width={56} />
                    <Tooltip formatter={moneyTooltip} cursor={{ fill: "rgba(42,120,214,0.08)" }} />
                    <Bar dataKey="value" name="Số tiền" radius={[4, 4, 0, 0]} maxBarSize={72}>
                      {totalBars.map((b) => (
                        <Cell key={b.key} fill={b.fill} />
                      ))}
                    </Bar>
                  </BarChart>
                ) : (
                  <ComposedChart data={chartRows} margin={{ top: 8, right: 8, left: 4, bottom: 4 }} barGap={2}>
                    <CartesianGrid stroke={GRID} vertical={false} />
                    <XAxis dataKey="column" tick={{ fontSize: 11, fill: AXIS }} interval={0} />
                    <YAxis tickFormatter={formatShortMoney} tick={{ fontSize: 11, fill: AXIS }} width={56} />
                    <Tooltip formatter={moneyTooltip} labelFormatter={(label) => columnLabel(String(label))} />
                    <Legend wrapperStyle={{ fontSize: 12 }} />
                    <Bar dataKey="revenue" name="Tổng thu" fill={SERIES.revenue} radius={[4, 4, 0, 0]} maxBarSize={28} />
                    <Bar dataKey="importCost" name="Tổng chi" fill={SERIES.cost} radius={[4, 4, 0, 0]} maxBarSize={28} />
                    <Line
                      dataKey="profit"
                      name="Lợi nhuận"
                      stroke={SERIES.profit}
                      strokeWidth={2}
                      dot={{ r: 4, strokeWidth: 2, stroke: "#fcfcfb" }}
                      type="linear"
                    />
                  </ComposedChart>
                )}
              </ResponsiveContainer>
            </div>
          </Panel>
        </div>
      ) : null}
    </div>
  );
}

export default Statistics;
