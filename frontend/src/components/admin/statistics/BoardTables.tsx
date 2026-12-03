import { useState } from "react";
import axios from "axios";
import useSWR from "swr";
import toast from "react-hot-toast";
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
  children,
}: {
  title: string;
  subtitle?: string;
  controls?: React.ReactNode;
  type: string;
  query: string;
  children: React.ReactNode;
}) {
  return (
    <div className="bg-white border border-gray-300">
      <div className="flex flex-wrap items-center gap-2 border-b border-gray-200 bg-[#f7f8fa] px-2 py-1.5">
        <span className="font-semibold">{title}</span>
        {controls}
        <span className="ml-auto">
          <ExportButtons type={type} query={query} />
        </span>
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
