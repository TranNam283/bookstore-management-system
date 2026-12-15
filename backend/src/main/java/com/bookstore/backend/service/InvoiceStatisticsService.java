package com.bookstore.backend.service;

import com.bookstore.backend.dto.ImportReceiptDTO;
import com.bookstore.backend.dto.OrderDTO;
import com.bookstore.backend.dto.OrderDetailDTO;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.time.temporal.IsoFields;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.function.Function;
import java.util.function.Predicate;
import java.util.function.ToDoubleFunction;
import org.springframework.stereotype.Service;

/**
 * Thống kê tổng tiền hóa đơn: 4 tab trong trang Thống kê của admin.
 *
 * <ul>
 *   <li>Tổng tiền hóa đơn theo thời gian: {@link #getFinanceTable(int, String, int, int)} (theo
 *       tháng / quý / năm) và {@link #getFinanceTable(LocalDate, LocalDate)} (từ ngày a đến ngày b)
 *   <li>Tổng tiền hóa đơn theo nhân viên: {@link #getStaffTable}
 *   <li>Tổng tiền hóa đơn theo khách hàng: {@link #getCustomerTable}
 *   <li>Tổng tiền hóa đơn theo sản phẩm: {@link #getProductTable}
 * </ul>
 *
 * <p>Cả 4 bảng dùng chung hàm {@link #pivotRows}: duyệt từng hóa đơn giao thành công, xác định hàng
 * (tổng thu / nhân viên / khách hàng / sách) và cột (tháng / quý / năm), rồi cộng tiền vào ô đó. Dữ
 * liệu lấy từ danh sách hóa đơn và phiếu nhập đã giữ trên RAM, không truy vấn lại database.
 */
@Service
public class InvoiceStatisticsService {

  private final OrderService orderService;
  private final ImportReceiptService importReceiptService;

  public InvoiceStatisticsService(
      OrderService orderService, ImportReceiptService importReceiptService) {
    this.orderService = orderService;
    this.importReceiptService = importReceiptService;
  }

  /** Một hàng của bảng chéo: nhãn, giá trị từng cột, cột TC (tổng hàng). */
  public record PivotRow(String key, String label, List<Double> values, double total) {}

  /** Bảng chéo đúng mẫu trên bảng: hàng x cột, cột TC, dòng TC (tổng từng cột). */
  public record PivotTable(
      String type,
      String title,
      String subtitle,
      String rowHeader,
      String unit,
      List<String> columns,
      List<PivotRow> rows,
      List<Double> columnTotals,
      double grandTotal,
      boolean showTotalRow,
      List<Map<String, Object>> topByColumn) {}

  /** Một dòng hàng đã bán (để thống kê theo sản phẩm). */
  private record ItemLine(
      String bookId, String title, LocalDate date, int quantity, double amount) {}

  /**
   * Gom dữ liệu thành bảng chéo: mỗi phần tử cho biết (hàng, cột, giá trị). Cộng dồn vào ô tương
   * ứng, cột TC = tổng các ô của hàng, các hàng sắp theo TC giảm dần (hàng đầu = top).
   */
  static <T> List<PivotRow> pivotRows(
      List<T> data,
      Function<T, String> rowKey,
      Function<T, String> rowLabel,
      Function<T, String> colKey,
      ToDoubleFunction<T> value,
      List<String> columns) {
    Map<String, double[]> cells = new LinkedHashMap<>(); // hàng -> giá trị các cột
    Map<String, String> labels = new HashMap<>();
    for (T item : data) {
      int col = columns.indexOf(colKey.apply(item)); // cột của phần tử
      if (col < 0) {
        continue; // không thuộc kỳ đang thống kê
      }
      String row = rowKey.apply(item);
      cells.computeIfAbsent(row, k -> new double[columns.size()])[col] += value.applyAsDouble(item);
      labels.putIfAbsent(row, rowLabel.apply(item));
    }
    List<PivotRow> rows = new ArrayList<>();
    cells.forEach(
        (key, values) ->
            rows.add(
                new PivotRow(
                    key,
                    labels.get(key),
                    Arrays.stream(values).boxed().toList(),
                    Arrays.stream(values).sum())));
    rows.sort(Comparator.comparingDouble(PivotRow::total).reversed());
    return rows;
  }

  private static PivotTable buildTable(
      String type,
      String title,
      String subtitle,
      String rowHeader,
      String unit,
      List<String> columns,
      List<PivotRow> rows,
      boolean showTotalRow,
      List<PivotRow> topSource) {
    List<Double> columnTotals = new ArrayList<>();
    for (int c = 0; c < columns.size(); c++) {
      final int col = c;
      columnTotals.add(rows.stream().mapToDouble(r -> r.values().get(col)).sum());
    }
    List<Map<String, Object>> top = new ArrayList<>();
    // dẫn đầu từng cột (ví dụ sản phẩm bán chạy nhất mỗi quý) - xét trên toàn bộ hàng
    if (topSource != null) {
      for (int c = 0; c < columns.size(); c++) {
        final int col = c;
        topSource.stream()
            .filter(r -> r.values().get(col) > 0)
            .max(Comparator.comparingDouble(r -> r.values().get(col)))
            .ifPresent(
                r -> {
                  Map<String, Object> m = new LinkedHashMap<>();
                  m.put("column", columns.get(col));
                  m.put("key", r.key());
                  m.put("label", r.label());
                  m.put("value", r.values().get(col));
                  top.add(m);
                });
      }
    }
    return new PivotTable(
        type,
        title,
        subtitle,
        rowHeader,
        unit,
        columns,
        rows,
        columnTotals,
        rows.stream().mapToDouble(PivotRow::total).sum(),
        showTotalRow,
        top);
  }

  private static List<String> quarterColumns() {
    return List.of("Q1", "Q2", "Q3", "Q4");
  }

  private static List<String> monthColumns() {
    List<String> months = new ArrayList<>();
    for (int m = 1; m <= 12; m++) {
      months.add("T" + m);
    }
    return months;
  }

  private static List<String> yearColumns(int fromYear, int toYear) {
    if (toYear < fromYear) {
      throw new IllegalArgumentException("Năm kết thúc phải lớn hơn hoặc bằng năm bắt đầu");
    }
    if (toYear - fromYear > 10) {
      throw new IllegalArgumentException("Chỉ thống kê tối đa 11 năm");
    }
    List<String> years = new ArrayList<>();
    for (int y = fromYear; y <= toYear; y++) {
      years.add(String.valueOf(y));
    }
    return years;
  }

  /** Cột của một ngày: "Q3" (theo quý), "T7" (theo tháng) hoặc "2026" (theo năm). */
  private static String columnOf(LocalDate date, String by) {
    if (date == null) {
      return "";
    }
    return switch (by) {
      case "month" -> "T" + date.getMonthValue();
      case "year" -> String.valueOf(date.getYear());
      default -> "Q" + date.get(IsoFields.QUARTER_OF_YEAR);
    };
  }

  private static String normalizeBy(String by) {
    return by == null ? "quarter" : by.trim().toLowerCase(Locale.ROOT);
  }

  /**
   * Mẫu b) Tổng thu (hóa đơn giao thành công) / tổng chi (phiếu nhập còn hiệu lực) / lợi nhuận =
   * thu - chi. Cột thời gian nằm ngang: T1..T12 hoặc Q1..Q4 của năm {@code year}, hoặc các năm
   * {@code fromYear}..{@code toYear}; cột TC = tổng của hàng.
   */
  public PivotTable getFinanceTable(int year, String by, int fromYear, int toYear) {
    String unit = normalizeBy(by);
    boolean byYear = "year".equals(unit);
    List<String> columns =
        switch (unit) {
          case "month" -> monthColumns();
          case "year" -> yearColumns(fromYear, toYear);
          default -> quarterColumns();
        };
    Predicate<LocalDate> inScope =
        d -> byYear ? d.getYear() >= fromYear && d.getYear() <= toYear : d.getYear() == year;
    String unitName = byYear ? "năm" : "month".equals(unit) ? "tháng" : "quý";
    return financeTable(
        FINANCE_TITLE + " theo " + unitName,
        byYear ? "Năm " + fromYear + " - " + toYear : "Năm " + year,
        byYear ? "Năm" : "Năm " + year,
        columns,
        inScope,
        d -> columnOf(d, unit));
  }

  /**
   * Mẫu 1) Tổng tiền hóa đơn từ ngày A đến ngày B (tính cả hai ngày): chỉ ba con số của cả khoảng
   * (tổng thu, tổng chi, lợi nhuận), không chia chi tiết theo kỳ: bảng không có cột thời gian, giá
   * trị nằm ở cột tổng của từng hàng.
   */
  public PivotTable getFinanceTable(LocalDate fromDate, LocalDate toDate) {
    if (fromDate == null || toDate == null) {
      throw new IllegalArgumentException("Chọn đủ từ ngày và đến ngày");
    }
    if (fromDate.isAfter(toDate)) {
      throw new IllegalArgumentException("Từ ngày phải trước hoặc bằng đến ngày");
    }
    // gom cả khoảng vào một cột rồi bỏ cột đó đi, chỉ giữ tổng của từng hàng
    PivotTable range =
        financeTable(
            FINANCE_TITLE + " theo khoảng thời gian",
            "Từ ngày " + DAY_FORMAT.format(fromDate) + " đến ngày " + DAY_FORMAT.format(toDate),
            "Khoản mục",
            List.of("range"),
            d -> !d.isBefore(fromDate) && !d.isAfter(toDate),
            d -> "range");
    List<PivotRow> totals =
        range.rows().stream()
            .map(r -> new PivotRow(r.key(), r.label(), List.of(), r.total()))
            .toList();
    return buildTable(
        range.type(),
        range.title(),
        range.subtitle(),
        range.rowHeader(),
        range.unit(),
        List.of(),
        totals,
        false,
        null);
  }

  /**
   * Dựng bảng thu / chi / lợi nhuận: tổng thu = hóa đơn giao thành công, tổng chi = phiếu nhập còn
   * hiệu lực, lợi nhuận = thu - chi; chỉ tính chứng từ có ngày lập thuộc {@code inScope}.
   */
  private PivotTable financeTable(
      String title,
      String subtitle,
      String rowHeader,
      List<String> columns,
      Predicate<LocalDate> inScope,
      Function<LocalDate, String> columnOf) {
    Predicate<LocalDateTime> inScopeTime = t -> t != null && inScope.test(t.toLocalDate());
    List<OrderDTO> orders =
        deliveredOrders(orderService.getCachedOrders()).stream()
            .filter(o -> inScopeTime.test(o.getCreatedAt()))
            .toList();
    List<ImportReceiptDTO> receipts =
        activeReceipts().stream().filter(r -> inScopeTime.test(r.getCreatedAt())).toList();

    PivotRow revenue =
        rowOrEmpty(
            pivotRows(
                orders,
                o -> "revenue",
                o -> REVENUE_LABEL,
                o -> columnOf.apply(dateOf(o.getCreatedAt())),
                o -> nz(o.getTotal()),
                columns),
            "revenue",
            REVENUE_LABEL,
            columns.size());
    PivotRow cost =
        rowOrEmpty(
            pivotRows(
                receipts,
                r -> "cost",
                r -> COST_LABEL,
                r -> columnOf.apply(dateOf(r.getCreatedAt())),
                r -> nz(r.getTotalAmount()),
                columns),
            "cost",
            COST_LABEL,
            columns.size());
    List<Double> profitValues = new ArrayList<>();
    for (int c = 0; c < columns.size(); c++) {
      profitValues.add(revenue.values().get(c) - cost.values().get(c));
    }
    PivotRow profit =
        new PivotRow("profit", PROFIT_LABEL, profitValues, revenue.total() - cost.total());

    return buildTable(
        "finance",
        title,
        subtitle,
        rowHeader,
        "đ",
        columns,
        List.of(revenue, cost, profit),
        false,
        null);
  }

  private static final String FINANCE_TITLE = "Thống kê tổng tiền hóa đơn";
  private static final DateTimeFormatter DAY_FORMAT = DateTimeFormatter.ofPattern("dd/MM/yyyy");

  private static final String REVENUE_LABEL = "Tổng thu";
  private static final String COST_LABEL = "Tổng chi";
  private static final String PROFIT_LABEL = "Lợi nhuận";

  private static PivotRow rowOrEmpty(List<PivotRow> rows, String key, String label, int size) {
    if (!rows.isEmpty()) {
      return rows.get(0);
    }
    List<Double> zeros = new ArrayList<>();
    for (int i = 0; i < size; i++) {
      zeros.add(0.0);
    }
    return new PivotRow(key, label, zeros, 0);
  }

  /**
   * Mẫu 2) Tổng tiền hóa đơn (giao thành công) theo nhân viên xác nhận đơn và quý (Q1..Q4 của năm
   * {@code year}) hoặc theo năm ({@code fromYear}..{@code toYear}); có cột TC và dòng TC.
   */
  public PivotTable getStaffTable(int year, String by, int fromYear, int toYear) {
    String unit = "year".equals(normalizeBy(by)) ? "year" : "quarter";
    boolean byYear = "year".equals(unit);
    List<String> columns = byYear ? yearColumns(fromYear, toYear) : quarterColumns();
    List<OrderDTO> orders =
        deliveredOrders(orderService.getCachedOrders()).stream()
            .filter(o -> byYear || (o.getCreatedAt() != null && o.getCreatedAt().getYear() == year))
            .toList();
    List<PivotRow> rows =
        pivotRows(
            orders,
            o -> o.getStaffId() == null ? "" : o.getStaffId(),
            o -> o.getStaffId() == null ? NO_STAFF_LABEL : o.getStaffName(),
            o -> columnOf(dateOf(o.getCreatedAt()), unit),
            o -> nz(o.getTotal()),
            columns);
    return buildTable(
        "staff",
        "Thống kê tổng tiền hóa đơn theo nhân viên và " + (byYear ? "năm" : "quý"),
        byYear ? "Năm " + fromYear + " - " + toYear : "Năm " + year,
        byYear ? "Nhân viên" : "Năm " + year,
        "đ",
        columns,
        rows,
        true,
        rows);
  }

  private static final String NO_STAFF_LABEL = "Chưa có nhân viên xác nhận";

  /**
   * Bảng sản phẩm theo tháng (T1..T12) hoặc quý (Q1..Q4) của năm {@code year}, hoặc theo năm
   * ({@code fromYear}..{@code toYear}). {@code rank} = quantity | amount chọn cách xếp hạng (mặc
   * định theo {@code measure}): ví dụ ô là tổng tiền nhưng top là sách bán nhiều cuốn nhất. Tham số
   * {@code top} giới hạn số sản phẩm trả về, ví dụ Top 5.
   */
  public PivotTable getProductTable(
      int year, String by, int fromYear, int toYear, String measure, String rank, int top) {
    String unit = normalizeBy(by);
    boolean byYear = "year".equals(unit);
    List<String> columns =
        switch (unit) {
          case "month" -> monthColumns();
          case "year" -> yearColumns(fromYear, toYear);
          default -> quarterColumns();
        };
    boolean quantity = "quantity".equalsIgnoreCase(measure);
    boolean rankByQuantity = rank == null ? quantity : "quantity".equalsIgnoreCase(rank);
    List<ItemLine> lines = new ArrayList<>();
    // Chỉ lấy đơn giao thành công trong kỳ, rồi tách từng mặt hàng để cộng theo sản phẩm.
    for (OrderDTO o : deliveredOrders(orderService.getCachedOrders())) {
      if (o.getCreatedAt() == null || o.getItems() == null) {
        continue;
      }
      int orderYear = o.getCreatedAt().getYear();
      if (byYear ? orderYear < fromYear || orderYear > toYear : orderYear != year) {
        continue;
      }
      for (OrderDetailDTO item : o.getItems()) {
        int qty = item.getQuantity() == null ? 0 : item.getQuantity();
        lines.add(
            new ItemLine(
                item.getBookId(),
                item.getTitle(),
                dateOf(o.getCreatedAt()),
                qty,
                nz(item.getLineTotal())));
      }
    }
    List<PivotRow> rows =
        pivotRows(
            lines,
            ItemLine::bookId,
            ItemLine::title,
            l -> columnOf(l.date(), unit),
            l -> quantity ? l.quantity() : l.amount(),
            columns);
    // Nếu bảng hiển thị doanh thu nhưng xếp theo số lượng bán (như Top 5), xếp theo measure riêng.
    if (rankByQuantity != quantity) {
      // xếp lại các hàng theo thứ hạng của đại lượng còn lại (cùng thứ tự với bảng của đại lượng
      // đó)
      List<PivotRow> ranking =
          pivotRows(
              lines,
              ItemLine::bookId,
              ItemLine::title,
              l -> columnOf(l.date(), unit),
              l -> rankByQuantity ? l.quantity() : l.amount(),
              columns);
      Map<String, Integer> position = new HashMap<>();
      for (int i = 0; i < ranking.size(); i++) {
        position.put(ranking.get(i).key(), i);
      }
      rows = new ArrayList<>(rows);
      rows.sort(Comparator.comparingInt(r -> position.getOrDefault(r.key(), Integer.MAX_VALUE)));
    }
    List<PivotRow> allRows = rows;
    // Giới hạn số sản phẩm theo top; phần còn lại được gộp để tổng vẫn chính xác.
    rows = limitRows(rows, top, columns.size());
    String unitName = byYear ? "năm" : "month".equals(unit) ? "tháng" : "quý";
    return buildTable(
        "product",
        "Thống kê "
            + (quantity ? "số cuốn bán" : "tổng tiền hóa đơn")
            + " theo sản phẩm và "
            + unitName,
        byYear ? "Năm " + fromYear + " - " + toYear : "Năm " + year,
        byYear ? "Sản phẩm" : "Năm " + year,
        quantity ? "cuốn" : "đ",
        columns,
        rows,
        true,
        allRows);
  }

  /**
   * Tương tự: tổng tiền hóa đơn (giao thành công) theo khách hàng và quý của một năm, hoặc theo
   * khách hàng và năm.
   */
  public PivotTable getCustomerTable(int year, String by, int fromYear, int toYear, int top) {
    String unit = "year".equalsIgnoreCase(by) ? "year" : "quarter";
    List<String> columns = "year".equals(unit) ? yearColumns(fromYear, toYear) : quarterColumns();
    List<OrderDTO> orders =
        deliveredOrders(orderService.getCachedOrders()).stream()
            .filter(
                o ->
                    "year".equals(unit)
                        || (o.getCreatedAt() != null && o.getCreatedAt().getYear() == year))
            .toList();
    List<PivotRow> rows =
        pivotRows(
            orders,
            // khóa là email tài khoản (phân biệt khách trùng tên), nhãn chỉ là họ tên
            o -> o.getAccountEmail() == null ? o.getFullname() : o.getAccountEmail(),
            OrderDTO::getFullname,
            o -> columnOf(dateOf(o.getCreatedAt()), unit),
            o -> nz(o.getTotal()),
            columns);
    List<PivotRow> allRows = rows;
    rows = limitRows(rows, top, columns.size());
    return buildTable(
        "customer",
        "Thống kê tổng tiền hóa đơn theo khách hàng và " + ("year".equals(unit) ? "năm" : "quý"),
        "year".equals(unit) ? "Năm " + fromYear + " - " + toYear : "Năm " + year,
        "year".equals(unit) ? "Khách hàng" : "Năm " + year,
        "đ",
        columns,
        rows,
        true,
        allRows);
  }

  /** Giữ {@code top} hàng đầu, các hàng còn lại gộp thành "Còn lại" để dòng TC vẫn đúng. */
  private static List<PivotRow> limitRows(List<PivotRow> rows, int top, int columnCount) {
    if (top <= 0 || rows.size() <= top) {
      return rows;
    }
    List<PivotRow> result = new ArrayList<>(rows.subList(0, top));
    double[] others = new double[columnCount];
    for (PivotRow r : rows.subList(top, rows.size())) {
      for (int c = 0; c < columnCount; c++) {
        others[c] += r.values().get(c);
      }
    }
    result.add(
        new PivotRow(
            "__others__",
            "Còn lại (" + (rows.size() - top) + ")",
            Arrays.stream(others).boxed().toList(),
            Arrays.stream(others).sum()));
    return result;
  }

  /**
   * Lấy bảng theo loại (dùng chung cho API, xuất Excel, xuất PDF); bảng finance với {@code
   * by=range} thống kê từ ngày {@code fromDate} đến ngày {@code toDate} (mặc định: đầu năm {@code
   * year} đến hôm nay).
   */
  public PivotTable getTable(
      String type,
      Integer year,
      String by,
      Integer fromYear,
      Integer toYear,
      LocalDate fromDate,
      LocalDate toDate,
      String measure,
      String rank,
      Integer top) {
    int y = year != null ? year : LocalDate.now().getYear();
    int from = fromYear != null ? fromYear : y - 2;
    int to = toYear != null ? toYear : y;
    int limit = top == null ? 0 : top;
    boolean byRange = "range".equals(normalizeBy(by));
    // Chọn hàm tính toán theo loại bảng mà API yêu cầu.
    return switch (type == null ? "" : type) {
      case "finance" ->
          byRange
              ? getFinanceTable(
                  fromDate != null ? fromDate : LocalDate.of(y, 1, 1),
                  toDate != null ? toDate : LocalDate.now())
              : getFinanceTable(y, by, from, to);
      case "staff" -> getStaffTable(y, by, from, to);
      case "product" -> getProductTable(y, by, from, to, measure, rank, limit);
      case "customer" -> getCustomerTable(y, by, from, to, limit);
      default ->
          throw new IllegalArgumentException(
              "Loại bảng thống kê không hợp lệ (finance, staff, product, customer)");
    };
  }

  // ===================================================== tiện ích

  /** Chỉ lấy hóa đơn giao thành công (status = 3). */
  private static List<OrderDTO> deliveredOrders(List<OrderDTO> orders) {
    return orders.stream()
        .filter(o -> o.getStatus() != null && o.getStatus() == StatisticsService.STATUS_DELIVERED)
        .toList();
  }

  /** Phiếu nhập còn hiệu lực (bỏ phiếu đã hủy) - nguồn của tổng chi. */
  private List<ImportReceiptDTO> activeReceipts() {
    return importReceiptService.getCachedReceipts().stream()
        .filter(r -> r.getStatus() == null || r.getStatus() == 1)
        .toList();
  }

  private static LocalDate dateOf(LocalDateTime dateTime) {
    return dateTime == null ? null : dateTime.toLocalDate();
  }

  private static double nz(Double value) {
    return value == null ? 0 : value;
  }
}
