import { useState } from "react";
import toast from "react-hot-toast";
import { Bar, BarChart, CartesianGrid, Legend, ResponsiveContainer, Tooltip, XAxis, YAxis } from "recharts";
import { useStatisticsTable } from "../../../hooks/admin/useStatistics";
import { downloadReport } from "../../../utils/download";
import { formatMoney, formatNumber, formatShortMoney } from "../../../utils/format";
import Loading from "../../Loading";

type PivotType = "staff" | "customer" | "product";
type By = "quarter" | "year";

const BY: { value: By; label: string }[] = [
  { value: "quarter", label: "Quý" },
  { value: "year", label: "Năm" },
];

/** Năm đầu tiên có thể chọn. */
const FIRST_YEAR = 2024;
/** Số hàng (nhân viên / khách hàng / sản phẩm) có tổng tiền cao nhất được vẽ trên biểu đồ. */
const CHART_ROWS = 10;
/** Màu từng cột thời gian (quý / năm) trên biểu đồ cột chồng. */
const COLUMN_COLORS = ["#2a78d6", "#eb6834", "#1baf7a", "#8b5cf6", "#e0a100", "#06b6d4", "#ec4899", "#64748b", "#84cc16", "#f97316", "#0ea5e9"];

const selectClass = "border border-gray-300 bg-white px-1.5 py-[2px] text-[12.5px]";
const btn = "rounded border border-gray-300 bg-white px-2 py-[2px] text-[12px] font-normal hover:bg-gray-50";

/** "Q1" -> "Quý 1"; năm giữ nguyên. */
const columnLabel = (column: string) => column.replace(/^Q(\d)/, "Quý $1");
const shorten = (text: string, max: number) => (text.length > max ? `${text.slice(0, max - 1)}…` : text);

function Panel({ title, right, children }: { title: string; right?: React.ReactNode; children: React.ReactNode }) {
  return (
    <div className="min-w-0 bg-white border border-gray-300">
      <div className="flex flex-wrap items-center justify-between gap-2 px-2 py-1.5 border-b border-gray-200 bg-[#f7f8fa]">
        <span className="font-semibold">{title}</span>
        {right}
      </div>
      <div className="p-2">{children}</div>
    </div>
  );
}

/**
 * Bảng chéo theo mẫu của giảng viên: mỗi hàng là một nhân viên / khách hàng / sản phẩm, cột là
 * Quý 1..4 của một năm hoặc các năm, cột Tổng cộng và dòng Tổng cộng; bên cạnh là biểu đồ cột chồng
 * (mỗi màu một quý / năm) của các hàng có tổng tiền cao nhất.
 */
function PivotReportTab({
  type,
  noun,
  defaultBy,
  quarterOnly = false,
}: {
  type: PivotType;
  noun: string;
  defaultBy: By;
  /** chỉ thống kê theo quý của một năm (không có lựa chọn theo năm) */
  quarterOnly?: boolean;
}) {
  const thisYear = new Date().getFullYear();
  const years = Array.from({ length: thisYear - FIRST_YEAR + 1 }, (_, i) => FIRST_YEAR + i);
  const [by, setBy] = useState<By>(defaultBy);
  const [year, setYear] = useState(thisYear);
  const [fromYear, setFromYear] = useState(Math.max(FIRST_YEAR, thisYear - 2));
  const [toYear, setToYear] = useState(thisYear);

  // top=0: lấy đủ mọi hàng (không gộp "Còn lại"); bảng sản phẩm tính theo tổng tiền
  const params: Record<string, string> =
    by === "year"
      ? { by, fromYear: String(fromYear), toYear: String(toYear), top: "0" }
      : { by, year: String(year), top: "0" };
  if (type === "product") params.measure = "amount";
  const query = new URLSearchParams(params).toString();
  const { data: table, isLoading, error } = useStatisticsTable(type, query);

  const exportReport = (kind: "excel" | "pdf", open = false) =>
    downloadReport(`/api/report/statistics/${type}/${kind}?${query}`, { open }).catch(() =>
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

  const period = by === "year" ? `năm ${fromYear} – ${toYear}` : `quý – năm ${year}`;
  const columns = table?.columns ?? [];
  const rows = table?.rows ?? [];
  const chartRows = rows.slice(0, CHART_ROWS).map((r) => ({
    label: shorten(r.label, 24),
    fullLabel: r.label,
    ...Object.fromEntries(columns.map((c, i) => [c, r.values[i]])),
  }));
  const isEmail = (key: string) => type === "customer" && key.includes("@");

  return (
    <div className="space-y-2">
      <div className="flex flex-wrap items-center gap-2 bg-white border border-gray-300 px-2 py-1.5">
        <span className="font-semibold">Thống kê theo {quarterOnly && "quý"}</span>
        {!quarterOnly && (
        <div className="flex">
          {BY.map((p, i) => (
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
        )}
        {by === "year" ? (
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
        <div className="grid grid-cols-1 lg:grid-cols-2 gap-2">
          <Panel
            title={`Tổng tiền hóa đơn theo ${noun} – ${period}`}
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
            <div className="overflow-auto max-h-[calc(100vh-240px)]">
              <table className="admin-table finance-table">
                <thead>
                  <tr>
                    <th>{table.rowHeader}</th>
                    {columns.map((c) => (
                      <th key={c} className="num">
                        {columnLabel(c)}
                      </th>
                    ))}
                    <th className="num">Tổng cộng</th>
                  </tr>
                </thead>
                <tbody>
                  {rows.length === 0 ? (
                    <tr>
                      <td colSpan={columns.length + 2} className="py-6 text-center text-gray-500">
                        Không có hóa đơn giao thành công trong {period}
                      </td>
                    </tr>
                  ) : (
                    rows.map((r) => (
                      <tr key={r.key || "none"}>
                        <td className={r.key ? "" : "italic text-gray-500"}>
                          <div>{r.label}</div>
                          {isEmail(r.key) && <div className="text-[11px] text-gray-500">{r.key}</div>}
                        </td>
                        {r.values.map((v, i) => (
                          <td key={i} className="num">
                            {formatNumber(v)}
                          </td>
                        ))}
                        <td className="num font-semibold">{formatNumber(r.total)}</td>
                      </tr>
                    ))
                  )}
                </tbody>
                {rows.length > 0 && (
                  <tfoot>
                    <tr>
                      <td>Tổng cộng</td>
                      {table.columnTotals.map((v, i) => (
                        <td key={i} className="num">
                          {formatNumber(v)}
                        </td>
                      ))}
                      <td className="num">{formatNumber(table.grandTotal)}</td>
                    </tr>
                  </tfoot>
                )}
              </table>
            </div>
          </Panel>
          <Panel
            title={`Biểu đồ tổng tiền hóa đơn theo ${noun}`}
            right={
              rows.length > CHART_ROWS ? (
                <span className="text-[12px] text-gray-500">
                  {CHART_ROWS} {noun} có tổng tiền cao nhất
                </span>
              ) : undefined
            }
          >
            {rows.length === 0 ? (
              <p className="py-12 text-center text-gray-500">Không có dữ liệu</p>
            ) : (
              <div style={{ height: Math.max(260, chartRows.length * 40 + 70) }}>
                <ResponsiveContainer width="100%" height="100%">
                  <BarChart data={chartRows} layout="vertical" margin={{ top: 4, right: 16, left: 8, bottom: 4 }}>
                    <CartesianGrid stroke="#e5e7eb" horizontal={false} />
                    <XAxis type="number" tickFormatter={formatShortMoney} tick={{ fontSize: 11, fill: "#52514e" }} />
                    <YAxis type="category" dataKey="label" tick={{ fontSize: 12, fill: "#52514e" }} width={160} />
                    <Tooltip
                      formatter={(value, name) => [formatMoney(Number(value)), columnLabel(String(name))]}
                      labelFormatter={(_, payload) => payload?.[0]?.payload?.fullLabel ?? ""}
                      cursor={{ fill: "rgba(42,120,214,0.08)" }}
                    />
                    <Legend wrapperStyle={{ fontSize: 12 }} formatter={(value) => columnLabel(String(value))} />
                    {columns.map((c, i) => (
                      <Bar key={c} dataKey={c} name={c} stackId="total" fill={COLUMN_COLORS[i % COLUMN_COLORS.length]} maxBarSize={26} />
                    ))}
                  </BarChart>
                </ResponsiveContainer>
              </div>
            )}
          </Panel>
        </div>
      ) : null}
    </div>
  );
}

/** Mẫu 2: tổng tiền hóa đơn theo nhân viên và quý / năm. */
export function StaffTableTab() {
  return <PivotReportTab type="staff" noun="nhân viên" defaultBy="quarter" />;
}

/** Mẫu 3: tổng tiền hóa đơn theo khách hàng và năm. */
export function CustomerTableTab() {
  return <PivotReportTab type="customer" noun="khách hàng" defaultBy="year" />;
}

/** Mẫu 4: tổng tiền hóa đơn theo sản phẩm và quý. */
export function ProductTableTab() {
  return <PivotReportTab type="product" noun="sản phẩm" defaultBy="quarter" quarterOnly />;
}
