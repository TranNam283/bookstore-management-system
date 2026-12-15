package com.bookstore.backend.service;

import com.bookstore.backend.dto.BookDTO;
import com.bookstore.backend.dto.ImportReceiptDTO;
import com.bookstore.backend.dto.OrderDTO;
import com.bookstore.backend.dto.OrderDetailDTO;
import com.bookstore.backend.dto.PromotionDTO;
import java.time.DayOfWeek;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.YearMonth;
import java.time.temporal.ChronoUnit;
import java.time.temporal.IsoFields;
import java.time.temporal.TemporalAdjusters;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.function.Function;
import java.util.stream.Collectors;
import org.springframework.stereotype.Service;

/**
 * Thống kê kinh doanh, tính hoàn toàn trên danh sách đơn hàng và phiếu nhập đã cache trên RAM.
 *
 * <p>Doanh thu (tổng thu) = tổng tiền các hóa đơn ở trạng thái 3 (Giao thành công). Tổng chi = tổng
 * tiền các phiếu nhập hàng. Lợi nhuận = tổng thu - tổng chi.
 *
 * <p>Hàng bán chạy = số cuốn trên các hóa đơn đã bán (đã xác nhận / đang giao / giao thành công;
 * không tính đơn chờ xác nhận, đã hủy, trả hàng), gộp theo sách và theo thể loại.
 *
 * <p>4 bảng "Tổng tiền hóa đơn theo thời gian / nhân viên / khách hàng / sản phẩm" nằm ở {@link
 * InvoiceStatisticsService}.
 */
@Service
public class StatisticsService {

  public static final int STATUS_DELIVERED = 3;
  public static final Set<Integer> SOLD_STATUSES = Set.of(1, 2, 3);
  private static final int MAX_DAY_PERIODS = 1100;
  private static final String NO_CATEGORY = "(Chưa phân loại)";

  public enum GroupBy {
    DAY,
    WEEK,
    MONTH,
    QUARTER,
    YEAR;

    public static GroupBy from(String value) {
      if (value == null || value.isBlank()) {
        return MONTH;
      }
      try {
        return GroupBy.valueOf(value.trim().toUpperCase(Locale.ROOT));
      } catch (IllegalArgumentException e) {
        throw new IllegalArgumentException(
            "Kiểu thống kê không hợp lệ (day, week, month, quarter, year): " + value);
      }
    }
  }

  private final OrderService orderService;
  private final ImportReceiptService importReceiptService;
  private final BookService bookService;

  public StatisticsService(
      OrderService orderService,
      ImportReceiptService importReceiptService,
      BookService bookService) {
    this.orderService = orderService;
    this.importReceiptService = importReceiptService;
    this.bookService = bookService;
  }

  // ===================================================== tổng quan (dashboard)

  public Map<String, Object> getOverview() {
    List<OrderDTO> delivered = deliveredOrders(orderService.getCachedOrders());
    List<ImportReceiptDTO> receipts = activeReceipts();
    LocalDate today = LocalDate.now();

    double totalRevenue = sum(delivered, OrderDTO::getTotal);
    double totalImportCost = receipts.stream().mapToDouble(r -> nz(r.getTotalAmount())).sum();
    List<OrderDTO> todayOrders =
        delivered.stream().filter(o -> today.equals(dateOf(o.getCreatedAt()))).toList();

    Map<String, Object> stats = new LinkedHashMap<>();
    stats.put("totalRevenue", totalRevenue);
    stats.put("todayRevenue", sum(todayOrders, OrderDTO::getTotal));
    stats.put("totalSoldQuantity", quantity(delivered));
    stats.put("todaySoldQuantity", quantity(todayOrders));
    stats.put("totalImportCost", totalImportCost);
    stats.put("totalProfit", totalRevenue - totalImportCost);
    stats.put("deliveredOrderCount", delivered.size());

    LocalDate from = YearMonth.now().minusMonths(11).atDay(1);
    stats.put(
        "monthlyRevenue",
        revenueRows(delivered, from, today, GroupBy.MONTH).stream()
            .map(
                row -> {
                  Map<String, Object> month = new LinkedHashMap<>();
                  month.put("month", row.get("period"));
                  month.put("label", row.get("label"));
                  month.put("orderCount", row.get("orderCount"));
                  month.put("revenue", row.get("revenue"));
                  return month;
                })
            .toList());
    stats.put("cachedAt", cachedAt());
    return stats;
  }

  /** Doanh thu từng kỳ cho biểu đồ trên trang tổng quan (dashboard). */
  private List<Map<String, Object>> revenueRows(
      List<OrderDTO> delivered, LocalDate from, LocalDate to, GroupBy groupBy) {
    Map<String, List<OrderDTO>> byPeriod =
        delivered.stream()
            .collect(Collectors.groupingBy(o -> periodKey(dateOf(o.getCreatedAt()), groupBy)));

    List<Map<String, Object>> rows = new ArrayList<>();
    for (LocalDate start : periods(from, to, groupBy)) {
      String key = periodKey(start, groupBy);
      List<OrderDTO> list = byPeriod.getOrDefault(key, List.of());
      Map<String, Object> row = new LinkedHashMap<>();
      row.put("period", key);
      row.put("label", periodLabel(start, groupBy));
      row.put("orderCount", list.size());
      row.put("totalQuantity", quantity(list));
      row.put("subtotal", sum(list, OrderDTO::getSubtotal));
      row.put("discountTotal", sum(list, OrderDTO::getDiscountTotal));
      row.put("revenue", sum(list, OrderDTO::getTotal));
      rows.add(row);
    }
    return rows;
  }

  // ===================================================== top sách bán chạy (dashboard, ảnh bìa tab
  // top 5)

  /** Một dòng sách đã bán trên hóa đơn, kèm thể loại lấy từ danh sách sách (RAM). */
  private record SoldLine(
      LocalDate date,
      String orderId,
      String bookId,
      String title,
      String image,
      String category,
      int quantity,
      double amount) {}

  /**
   * Top sách & thể loại bán chạy trong một kỳ (ngày / tuần / tháng / quý / năm chứa ngày {@code
   * date}) hoặc trong khoảng {@code from} - {@code to}; so sánh với kỳ liền trước.
   */
  public Map<String, Object> getTopBooks(
      GroupBy period,
      LocalDate date,
      LocalDate from,
      LocalDate to,
      int limit,
      boolean deliveredOnly) {
    LocalDate start;
    LocalDate end;
    LocalDate prevStart;
    LocalDate prevEnd;
    String label;
    String prevLabel;
    if (from != null || to != null) {
      LocalDate[] range = resolveRange(from, to, orderService.getCachedOrders());
      start = range[0];
      end = range[1];
      long days = ChronoUnit.DAYS.between(start, end) + 1;
      prevEnd = start.minusDays(1);
      prevStart = prevEnd.minusDays(days - 1);
      label = formatDay(start) + " – " + formatDay(end);
      prevLabel = formatDay(prevStart) + " – " + formatDay(prevEnd);
    } else {
      LocalDate anchor = date != null ? date : LocalDate.now();
      start = periodStart(anchor, period);
      end = periodEnd(start, period);
      prevStart = periodStart(start.minusDays(1), period);
      prevEnd = start.minusDays(1);
      label = periodTitle(start, period);
      prevLabel = periodTitle(prevStart, period);
    }

    List<SoldLine> all = soldLines(deliveredOnly);
    List<SoldLine> current = linesBetween(all, start, end);
    List<SoldLine> previous = linesBetween(all, prevStart, prevEnd);

    Map<String, Object> summary = salesSummary(current);
    summary.put("previousQuantity", totalQuantity(previous));
    summary.put("previousRevenue", totalAmount(previous));

    Map<String, Object> result = new LinkedHashMap<>();
    result.put("period", period.name().toLowerCase(Locale.ROOT));
    result.put("from", start);
    result.put("to", end);
    result.put("label", label);
    result.put("previousFrom", prevStart);
    result.put("previousTo", prevEnd);
    result.put("previousLabel", prevLabel);
    result.put("deliveredOnly", deliveredOnly);
    result.put("books", rankBooks(current, previous, limit));
    result.put("categories", rankCategories(current, previous));
    result.put("summary", summary);
    result.put("cachedAt", cachedAt());
    return result;
  }

  private List<SoldLine> soldLines(boolean deliveredOnly) {
    Map<String, BookDTO> books = bookMap();
    Set<Integer> statuses = deliveredOnly ? Set.of(STATUS_DELIVERED) : SOLD_STATUSES;
    List<SoldLine> lines = new ArrayList<>();
    for (OrderDTO order : orderService.getCachedOrders()) {
      LocalDate date = dateOf(order.getCreatedAt());
      if (date == null
          || order.getStatus() == null
          || !statuses.contains(order.getStatus())
          || order.getItems() == null) {
        continue;
      }
      String orderId = Objects.requireNonNullElse(order.getId(), order.getOrderCode());
      for (OrderDetailDTO item : order.getItems()) {
        int qty = item.getQuantity() == null ? 0 : item.getQuantity();
        if (qty <= 0) {
          continue;
        }
        BookDTO book = item.getBookId() == null ? null : books.get(item.getBookId());
        String bookId = item.getBookId() != null ? item.getBookId() : item.getTitle();
        String title = book != null ? book.getTitle() : item.getTitle();
        String category =
            book != null && book.getCategory() != null && book.getCategory().getName() != null
                ? book.getCategory().getName().trim()
                : NO_CATEGORY;
        String image = null;
        if (book != null && book.getImages() != null && !book.getImages().isEmpty()) {
          image = book.getImages().get(0).getImage();
        } else if (item.getImages() != null && !item.getImages().isEmpty()) {
          image = item.getImages().get(0);
        }
        double amount =
            item.getLineTotal() != null
                ? item.getLineTotal()
                : qty * (nz(item.getPrice()) - nz(item.getDiscount()));
        lines.add(new SoldLine(date, orderId, bookId, title, image, category, qty, amount));
      }
    }
    return lines;
  }

  private Map<String, BookDTO> bookMap() {
    Map<String, BookDTO> map = new HashMap<>();
    if (bookService != null) {
      bookService.getCachedBooks().forEach(b -> map.put(b.getId(), b));
    }
    return map;
  }

  /** Xếp hạng sách theo số cuốn bán ra (bằng nhau thì theo doanh thu). */
  private List<Map<String, Object>> rankBooks(
      List<SoldLine> lines, List<SoldLine> previous, int limit) {
    Map<String, BookDTO> books = bookMap();
    Map<String, Long> previousQty = new HashMap<>();
    previous.forEach(l -> previousQty.merge(l.bookId(), (long) l.quantity(), Long::sum));
    long total = totalQuantity(lines);

    List<Map<String, Object>> rows = new ArrayList<>();
    Map<String, List<SoldLine>> grouped =
        lines.stream()
            .collect(
                Collectors.groupingBy(SoldLine::bookId, LinkedHashMap::new, Collectors.toList()));
    for (Map.Entry<String, List<SoldLine>> entry : grouped.entrySet()) {
      List<SoldLine> group = entry.getValue();
      SoldLine sample = group.get(0);
      BookDTO book = books.get(entry.getKey());
      long qty = totalQuantity(group);
      long prev = previousQty.getOrDefault(entry.getKey(), 0L);
      Map<String, Object> row = new LinkedHashMap<>();
      row.put("bookId", entry.getKey());
      row.put("title", sample.title());
      row.put("image", sample.image());
      row.put("category", sample.category());
      row.put(
          "author",
          book != null && book.getAuthor() != null ? book.getAuthor().getFullname() : null);
      row.put("price", book == null ? null : book.getPrice() - book.getDiscount());
      row.put("stock", book == null ? null : book.getStock());
      row.put("quantity", qty);
      row.put("revenue", totalAmount(group));
      row.put("orderCount", group.stream().map(SoldLine::orderId).distinct().count());
      row.put("share", total == 0 ? 0 : qty / (double) total);
      row.put("previousQuantity", prev);
      row.put("change", qty - prev);
      rows.add(row);
    }
    rows.sort(SALES_ORDER);
    List<Map<String, Object>> top =
        new ArrayList<>(rows.subList(0, Math.min(Math.max(limit, 1), rows.size())));
    rankRows(top);
    return top;
  }

  /** Xếp hạng thể loại theo số cuốn bán ra, kèm sách bán chạy nhất của thể loại. */
  private static List<Map<String, Object>> rankCategories(
      List<SoldLine> lines, List<SoldLine> previous) {
    Map<String, Long> previousQty = new HashMap<>();
    previous.forEach(l -> previousQty.merge(l.category(), (long) l.quantity(), Long::sum));
    long total = totalQuantity(lines);

    List<Map<String, Object>> rows = new ArrayList<>();
    Map<String, List<SoldLine>> grouped =
        lines.stream()
            .collect(
                Collectors.groupingBy(SoldLine::category, LinkedHashMap::new, Collectors.toList()));
    for (Map.Entry<String, List<SoldLine>> entry : grouped.entrySet()) {
      List<SoldLine> group = entry.getValue();
      Map<String, Long> qtyByBook = new LinkedHashMap<>();
      group.forEach(l -> qtyByBook.merge(l.title(), (long) l.quantity(), Long::sum));
      long qty = totalQuantity(group);
      long prev = previousQty.getOrDefault(entry.getKey(), 0L);
      Map<String, Object> row = new LinkedHashMap<>();
      row.put("name", entry.getKey());
      row.put("quantity", qty);
      row.put("revenue", totalAmount(group));
      row.put("bookCount", group.stream().map(SoldLine::bookId).distinct().count());
      row.put("orderCount", group.stream().map(SoldLine::orderId).distinct().count());
      row.put("share", total == 0 ? 0 : qty / (double) total);
      row.put(
          "topBook",
          qtyByBook.entrySet().stream()
              .max(Map.Entry.comparingByValue())
              .map(Map.Entry::getKey)
              .orElse(null));
      row.put("previousQuantity", prev);
      row.put("change", qty - prev);
      rows.add(row);
    }
    rows.sort(SALES_ORDER);
    rankRows(rows);
    return rows;
  }

  private static final Comparator<Map<String, Object>> SALES_ORDER =
      Comparator.comparingLong((Map<String, Object> r) -> ((Number) r.get("quantity")).longValue())
          .thenComparingDouble(r -> ((Number) r.get("revenue")).doubleValue())
          .reversed();

  private static void rankRows(List<Map<String, Object>> rows) {
    for (int i = 0; i < rows.size(); i++) {
      Map<String, Object> ranked = new LinkedHashMap<>();
      ranked.put("rank", i + 1);
      ranked.putAll(rows.get(i));
      rows.set(i, ranked);
    }
  }

  private static Map<String, Object> salesSummary(List<SoldLine> lines) {
    Map<String, Object> summary = new LinkedHashMap<>();
    summary.put("quantity", totalQuantity(lines));
    summary.put("revenue", totalAmount(lines));
    summary.put("orderCount", lines.stream().map(SoldLine::orderId).distinct().count());
    summary.put("bookCount", lines.stream().map(SoldLine::bookId).distinct().count());
    return summary;
  }

  private static List<SoldLine> linesBetween(List<SoldLine> lines, LocalDate from, LocalDate to) {
    return lines.stream().filter(l -> within(l.date(), from, to)).toList();
  }

  private static long totalQuantity(List<SoldLine> lines) {
    return lines.stream().mapToLong(SoldLine::quantity).sum();
  }

  private static double totalAmount(List<SoldLine> lines) {
    return lines.stream().mapToDouble(SoldLine::amount).sum();
  }

  // ===================================================== hiệu quả khuyến mãi

  /**
   * Hiệu quả từng chương trình khuyến mãi, tính trên cache hóa đơn đã bán: số đơn, số cuốn, tổng
   * tiền đã giảm cho khách, doanh thu các dòng hàng được khuyến mãi.
   */
  public Map<String, PromotionDTO> getPromotionEffects() {
    Map<String, PromotionDTO> effects = new HashMap<>();
    Map<String, Set<String>> ordersByPromotion = new HashMap<>();
    for (OrderDTO order : orderService.getCachedOrders()) {
      if (order.getStatus() == null
          || !SOLD_STATUSES.contains(order.getStatus())
          || order.getItems() == null) {
        continue;
      }
      for (OrderDetailDTO item : order.getItems()) {
        if (item.getPromotionId() == null) {
          continue;
        }
        PromotionDTO e = effects.computeIfAbsent(item.getPromotionId(), k -> new PromotionDTO());
        ordersByPromotion
            .computeIfAbsent(item.getPromotionId(), k -> new HashSet<>())
            .add(Objects.requireNonNullElse(order.getId(), order.getOrderCode()));
        e.setQuantity(e.getQuantity() + (item.getQuantity() == null ? 0 : item.getQuantity()));
        e.setDiscountTotal(e.getDiscountTotal() + nz(item.getDiscountAmount()));
        e.setRevenue(e.getRevenue() + nz(item.getLineTotal()));
      }
    }
    // khuyến mãi theo hóa đơn: tiền giảm trên cả đơn, doanh thu = tổng thanh toán của đơn
    for (OrderDTO order : orderService.getCachedOrders()) {
      if (order.getOrderPromotionId() == null
          || order.getStatus() == null
          || !SOLD_STATUSES.contains(order.getStatus())) {
        continue;
      }
      PromotionDTO e =
          effects.computeIfAbsent(order.getOrderPromotionId(), k -> new PromotionDTO());
      ordersByPromotion
          .computeIfAbsent(order.getOrderPromotionId(), k -> new HashSet<>())
          .add(Objects.requireNonNullElse(order.getId(), order.getOrderCode()));
      e.setQuantity(
          e.getQuantity() + (order.getTotalQuantity() == null ? 0 : order.getTotalQuantity()));
      e.setDiscountTotal(e.getDiscountTotal() + nz(order.getOrderDiscount()));
      e.setRevenue(e.getRevenue() + nz(order.getTotal()));
    }
    ordersByPromotion.forEach((id, orders) -> effects.get(id).setOrderCount(orders.size()));
    return effects;
  }

  /** Các hóa đơn có dòng hàng áp chương trình khuyến mãi {@code promotionId} (mới nhất trước). */
  public List<Map<String, Object>> getPromotionOrders(String promotionId) {
    List<Map<String, Object>> rows = new ArrayList<>();
    for (OrderDTO order : orderService.getCachedOrders()) {
      if (order.getItems() == null) {
        continue;
      }
      Map<String, Object> row = new LinkedHashMap<>();
      if (promotionId.equals(order.getOrderPromotionId())) {
        // khuyến mãi theo hóa đơn: giảm trên cả đơn
        row.put("orderId", order.getId());
        row.put("orderCode", order.getOrderCode());
        row.put("createdAt", order.getCreatedAt());
        row.put("customer", order.getFullname());
        row.put("status", order.getStatus());
        row.put("quantity", order.getTotalQuantity() == null ? 0 : order.getTotalQuantity());
        row.put("discountAmount", nz(order.getOrderDiscount()));
        row.put("lineTotal", nz(order.getTotal()));
        rows.add(row);
        continue;
      }
      List<OrderDetailDTO> lines =
          order.getItems().stream().filter(i -> promotionId.equals(i.getPromotionId())).toList();
      if (lines.isEmpty()) {
        continue;
      }
      row.put("orderId", order.getId());
      row.put("orderCode", order.getOrderCode());
      row.put("createdAt", order.getCreatedAt());
      row.put("customer", order.getFullname());
      row.put("status", order.getStatus());
      row.put(
          "quantity",
          lines.stream().mapToInt(i -> i.getQuantity() == null ? 0 : i.getQuantity()).sum());
      row.put("discountAmount", lines.stream().mapToDouble(i -> nz(i.getDiscountAmount())).sum());
      row.put("lineTotal", lines.stream().mapToDouble(i -> nz(i.getLineTotal())).sum());
      rows.add(row);
    }
    rows.sort(
        Comparator.comparing(
                (Map<String, Object> r) -> (LocalDateTime) r.get("createdAt"),
                Comparator.nullsLast(Comparator.naturalOrder()))
            .reversed());
    return rows;
  }

  // ===================================================== tiện ích

  /** Phiếu nhập còn hiệu lực (bỏ phiếu đã hủy) - nguồn của tổng chi. */
  private List<ImportReceiptDTO> activeReceipts() {
    return importReceiptService.getCachedReceipts().stream()
        .filter(r -> r.getStatus() == null || r.getStatus() == 1)
        .toList();
  }

  private Instant cachedAt() {
    Instant orders = orderService.getOrdersCachedAt();
    Instant receipts = importReceiptService.getReceiptsCachedAt();
    if (orders == null) {
      return receipts;
    }
    if (receipts == null) {
      return orders;
    }
    return orders.isBefore(receipts) ? orders : receipts;
  }

  private static LocalDate[] resolveRange(LocalDate from, LocalDate to, List<OrderDTO> orders) {
    LocalDate end = to != null ? to : LocalDate.now();
    LocalDate start = from;
    if (start == null) {
      start =
          orders.stream()
              .map(o -> dateOf(o.getCreatedAt()))
              .filter(Objects::nonNull)
              .min(LocalDate::compareTo)
              .orElse(end.withDayOfYear(1));
    }
    if (start.isAfter(end)) {
      throw new IllegalArgumentException("Ngày bắt đầu phải trước hoặc bằng ngày kết thúc");
    }
    return new LocalDate[] {start, end};
  }

  static List<LocalDate> periods(LocalDate from, LocalDate to, GroupBy groupBy) {
    if (groupBy == GroupBy.DAY && ChronoUnit.DAYS.between(from, to) > MAX_DAY_PERIODS) {
      throw new IllegalArgumentException(
          "Khoảng thời gian quá dài để thống kê theo ngày, hãy chọn theo tháng / quý / năm");
    }
    List<LocalDate> result = new ArrayList<>();
    LocalDate cursor = periodStart(from, groupBy);
    while (!cursor.isAfter(to)) {
      result.add(cursor);
      cursor =
          switch (groupBy) {
            case DAY -> cursor.plusDays(1);
            case WEEK -> cursor.plusWeeks(1);
            case MONTH -> cursor.plusMonths(1);
            case QUARTER -> cursor.plusMonths(3);
            case YEAR -> cursor.plusYears(1);
          };
    }
    return result;
  }

  private static LocalDate periodStart(LocalDate date, GroupBy groupBy) {
    return switch (groupBy) {
      case DAY -> date;
      case WEEK -> date.with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY));
      case MONTH -> date.withDayOfMonth(1);
      case QUARTER ->
          date.withMonth((date.get(IsoFields.QUARTER_OF_YEAR) - 1) * 3 + 1).withDayOfMonth(1);
      case YEAR -> date.withDayOfYear(1);
    };
  }

  /** Ngày cuối của kỳ chứa {@code date}. */
  static LocalDate periodEnd(LocalDate date, GroupBy groupBy) {
    LocalDate begin = periodStart(date, groupBy);
    LocalDate next =
        switch (groupBy) {
          case DAY -> begin.plusDays(1);
          case WEEK -> begin.plusWeeks(1);
          case MONTH -> begin.plusMonths(1);
          case QUARTER -> begin.plusMonths(3);
          case YEAR -> begin.plusYears(1);
        };
    return next.minusDays(1);
  }

  static String periodKey(LocalDate date, GroupBy groupBy) {
    if (date == null) {
      return "";
    }
    return switch (groupBy) {
      case DAY -> date.toString();
      case WEEK ->
          String.format(
              "%d-W%02d",
              date.get(IsoFields.WEEK_BASED_YEAR), date.get(IsoFields.WEEK_OF_WEEK_BASED_YEAR));
      case MONTH -> YearMonth.from(date).toString();
      case QUARTER -> date.getYear() + "-Q" + date.get(IsoFields.QUARTER_OF_YEAR);
      case YEAR -> String.valueOf(date.getYear());
    };
  }

  /** Tiêu đề đầy đủ của kỳ: "Ngày 28/11/2026", "Tháng 11/2026", "Quý 4/2026"... */
  private static String periodTitle(LocalDate date, GroupBy groupBy) {
    return switch (groupBy) {
      case DAY -> "Ngày " + formatDay(date);
      case MONTH -> "Tháng " + periodLabel(date, groupBy);
      default -> periodLabel(date, groupBy);
    };
  }

  private static String periodLabel(LocalDate date, GroupBy groupBy) {
    return switch (groupBy) {
      case DAY ->
          String.format("%02d/%02d/%d", date.getDayOfMonth(), date.getMonthValue(), date.getYear());
      case WEEK -> {
        LocalDate monday = periodStart(date, GroupBy.WEEK);
        yield String.format(
            "Tuần %d/%d (%02d/%02d – %s)",
            monday.get(IsoFields.WEEK_OF_WEEK_BASED_YEAR),
            monday.get(IsoFields.WEEK_BASED_YEAR),
            monday.getDayOfMonth(),
            monday.getMonthValue(),
            formatDay(monday.plusDays(6)));
      }
      case MONTH -> String.format("%02d/%d", date.getMonthValue(), date.getYear());
      case QUARTER -> "Quý " + date.get(IsoFields.QUARTER_OF_YEAR) + "/" + date.getYear();
      case YEAR -> "Năm " + date.getYear();
    };
  }

  private static String formatDay(LocalDate date) {
    return String.format(
        "%02d/%02d/%d", date.getDayOfMonth(), date.getMonthValue(), date.getYear());
  }

  private static List<OrderDTO> deliveredOrders(List<OrderDTO> orders) {
    return orders.stream()
        .filter(o -> o.getStatus() != null && o.getStatus() == STATUS_DELIVERED)
        .toList();
  }

  private static boolean within(LocalDate date, LocalDate from, LocalDate to) {
    return date != null && !date.isBefore(from) && !date.isAfter(to);
  }

  private static LocalDate dateOf(LocalDateTime dateTime) {
    return dateTime == null ? null : dateTime.toLocalDate();
  }

  private static double sum(List<OrderDTO> orders, Function<OrderDTO, Double> field) {
    return orders.stream().mapToDouble(o -> nz(field.apply(o))).sum();
  }

  private static long quantity(List<OrderDTO> orders) {
    return orders.stream()
        .mapToLong(o -> o.getTotalQuantity() == null ? 0 : o.getTotalQuantity())
        .sum();
  }

  private static double nz(Double value) {
    return value == null ? 0 : value;
  }
}
