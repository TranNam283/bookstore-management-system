package com.bookstore.backend.controller;

import com.bookstore.backend.dto.BookDTO;
import com.bookstore.backend.dto.CustomerSummaryDTO;
import com.bookstore.backend.dto.OrderDTO;
import com.bookstore.backend.dto.search.AdvancedSearchRequest;
import com.bookstore.backend.service.BookService;
import com.bookstore.backend.service.CustomerService;
import com.bookstore.backend.service.ExcelImportService;
import com.bookstore.backend.service.ExcelService;
import com.bookstore.backend.service.ImportReceiptService;
import com.bookstore.backend.service.InvoiceStatisticsService;
import com.bookstore.backend.service.InvoiceStatisticsService.PivotTable;
import com.bookstore.backend.service.OrderService;
import com.bookstore.backend.service.PdfReportService;
import com.bookstore.backend.utils.CurrentUserResolver;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.CrossOrigin;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/** Lập báo cáo: xuất Excel (.xlsx), xuất PDF (in ấn), tải file Excel mẫu. */
@RestController
@RequestMapping("/api/report")
@CrossOrigin(origins = "*", exposedHeaders = HttpHeaders.CONTENT_DISPOSITION)
public class ReportController {

  private static final MediaType XLSX =
      MediaType.parseMediaType("application/vnd.openxmlformats-officedocument.spreadsheetml.sheet");

  private final InvoiceStatisticsService invoiceStatisticsService;
  private final OrderService orderService;
  private final ImportReceiptService importReceiptService;
  private final CustomerService customerService;
  private final BookService bookService;
  private final ExcelService excelService;
  private final ExcelImportService excelImportService;
  private final PdfReportService pdfReportService;
  private final CurrentUserResolver currentUserResolver;

  public ReportController(
      InvoiceStatisticsService invoiceStatisticsService,
      OrderService orderService,
      ImportReceiptService importReceiptService,
      CustomerService customerService,
      BookService bookService,
      ExcelService excelService,
      ExcelImportService excelImportService,
      PdfReportService pdfReportService,
      CurrentUserResolver currentUserResolver) {
    this.invoiceStatisticsService = invoiceStatisticsService;
    this.orderService = orderService;
    this.importReceiptService = importReceiptService;
    this.customerService = customerService;
    this.bookService = bookService;
    this.excelService = excelService;
    this.excelImportService = excelImportService;
    this.pdfReportService = pdfReportService;
    this.currentUserResolver = currentUserResolver;
  }

  private static ResponseEntity<byte[]> file(byte[] bytes, String filename, MediaType type) {
    String encoded = URLEncoder.encode(filename, StandardCharsets.UTF_8).replace("+", "%20");
    return ResponseEntity.ok()
        .contentType(type)
        .header(
            HttpHeaders.CONTENT_DISPOSITION,
            "attachment; filename=\""
                + filename.replaceAll("[^A-Za-z0-9._-]", "_")
                + "\";"
                + " filename*=UTF-8''"
                + encoded)
        .body(bytes);
  }

  private static String stamp() {
    return LocalDate.now().toString();
  }

  // ===================================================== báo cáo thống kê (bảng chéo)

  @GetMapping("/statistics/{type}/excel")
  public ResponseEntity<byte[]> statisticsExcel(
      @PathVariable String type,
      @RequestParam(required = false) Integer year,
      @RequestParam(required = false) String by,
      @RequestParam(required = false) Integer fromYear,
      @RequestParam(required = false) Integer toYear,
      @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE)
          LocalDate fromDate,
      @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE)
          LocalDate toDate,
      @RequestParam(required = false) String measure,
      @RequestParam(required = false) String rank,
      @RequestParam(required = false) Integer top) {
    PivotTable table =
        invoiceStatisticsService.getTable(
            type, year, by, fromYear, toYear, fromDate, toDate, measure, rank, top);
    return file(excelService.writePivot(table), "thong-ke-" + type + "-" + stamp() + ".xlsx", XLSX);
  }

  // PDF để xem / in ấn; người lập báo cáo lấy từ tài khoản đang đăng nhập
  @GetMapping("/statistics/{type}/pdf")
  public ResponseEntity<byte[]> statisticsPdf(
      @PathVariable String type,
      @RequestParam(required = false) Integer year,
      @RequestParam(required = false) String by,
      @RequestParam(required = false) Integer fromYear,
      @RequestParam(required = false) Integer toYear,
      @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE)
          LocalDate fromDate,
      @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE)
          LocalDate toDate,
      @RequestParam(required = false) String measure,
      @RequestParam(required = false) String rank,
      @RequestParam(required = false) Integer top,
      @RequestHeader(value = "Authorization", required = false) String authHeader) {
    PivotTable table =
        invoiceStatisticsService.getTable(
            type, year, by, fromYear, toYear, fromDate, toDate, measure, rank, top);
    String preparedBy =
        currentUserResolver
            .resolve(authHeader)
            .map(u -> String.valueOf(u.get("fullname")))
            .orElse(null);
    return file(
        pdfReportService.pivotReport(table, preparedBy),
        "bao-cao-" + type + "-" + stamp() + ".pdf",
        MediaType.APPLICATION_PDF);
  }

  // ===================================================== chứng từ PDF

  @GetMapping("/invoice/{orderId}/pdf")
  public ResponseEntity<byte[]> invoicePdf(@PathVariable String orderId) {
    OrderDTO order = orderService.getOrderById(orderId);
    return file(
        pdfReportService.invoice(order),
        "hoa-don-" + order.getOrderCode() + ".pdf",
        MediaType.APPLICATION_PDF);
  }

  @GetMapping("/import-receipt/{id}/pdf")
  public ResponseEntity<byte[]> importReceiptPdf(@PathVariable String id) {
    var receipt = importReceiptService.getById(id);
    return file(
        pdfReportService.importReceipt(receipt),
        "phieu-nhap-" + receipt.getReceiptCode() + ".pdf",
        MediaType.APPLICATION_PDF);
  }

  // ===================================================== danh sách ra Excel

  // hóa đơn theo đúng bộ lọc nâng cao đang dùng ở trang Hóa đơn
  @PostMapping("/orders/excel")
  public ResponseEntity<byte[]> ordersExcel(
      @RequestBody(required = false) AdvancedSearchRequest request) {
    List<OrderDTO> orders = orderService.filterOrders(request);
    List<List<Object>> rows = new ArrayList<>();
    double sub = 0;
    double disc = 0;
    double orderDisc = 0;
    double voucher = 0;
    double total = 0;
    for (OrderDTO o : orders) {
      rows.add(
          List.of(
              o.getOrderCode(),
              o.getCreatedAt(),
              o.getFullname(),
              nn(o.getPhone()),
              nn(o.getCity()),
              nn(o.getPaymethod()).toUpperCase(),
              statusText(o.getStatus()),
              nn(o.getStaffName()),
              o.getTotalQuantity() == null ? 0 : o.getTotalQuantity(),
              nz(o.getSubtotal()),
              nz(o.getDiscountTotal()),
              nz(o.getOrderDiscount()),
              nn(o.getVoucherCode()),
              nz(o.getVoucherDiscount()),
              nz(o.getTotal())));
      sub += nz(o.getSubtotal());
      disc += nz(o.getDiscountTotal());
      orderDisc += nz(o.getOrderDiscount());
      voucher += nz(o.getVoucherDiscount());
      total += nz(o.getTotal());
    }
    List<Object> totalRow =
        List.of(
            "TC (" + orders.size() + " hóa đơn)",
            "",
            "",
            "",
            "",
            "",
            "",
            "",
            orders.stream()
                .mapToInt(o -> o.getTotalQuantity() == null ? 0 : o.getTotalQuantity())
                .sum(),
            sub,
            disc,
            orderDisc,
            "",
            voucher,
            total);
    byte[] bytes =
        excelService.writeTable(
            "Danh sách hóa đơn",
            "Theo bộ lọc tìm kiếm nâng cao (dữ liệu RAM)",
            List.of(
                "Mã HĐ",
                "Ngày đặt",
                "Người nhận",
                "Điện thoại",
                "Thành phố",
                "Thanh toán",
                "Trạng thái",
                "NV xác nhận",
                "Số cuốn",
                "Tiền hàng",
                "Giảm giá SP",
                "Giảm theo HĐ",
                "Voucher",
                "Giảm voucher",
                "Tổng tiền"),
            rows,
            totalRow);
    return file(bytes, "hoa-don-" + stamp() + ".xlsx", XLSX);
  }

  @GetMapping("/books/excel")
  public ResponseEntity<byte[]> booksExcel() {
    List<List<Object>> rows = new ArrayList<>();
    for (BookDTO b : bookService.getCachedBooks()) {
      rows.add(
          List.of(
              b.getTitle(),
              b.getAuthor() != null ? b.getAuthor().getFullname() : "",
              b.getPublisher() != null ? b.getPublisher().getName() : "",
              b.getCategory() != null ? b.getCategory().getName().trim() : "",
              b.getPrice(),
              b.getDiscount(),
              b.getStock(),
              b.getTotalSold(),
              b.getStatus() == 1 ? "Đang bán" : "Ngừng bán"));
    }
    byte[] bytes =
        excelService.writeTable(
            "Danh sách sách",
            "Toàn bộ sách trong hệ thống",
            List.of(
                "Tên sách",
                "Tác giả",
                "Nhà xuất bản",
                "Thể loại",
                "Giá bán",
                "Giảm giá / cuốn",
                "Tồn kho",
                "Đã bán",
                "Trạng thái"),
            rows,
            null);
    return file(bytes, "sach-" + stamp() + ".xlsx", XLSX);
  }

  @GetMapping("/customers/excel")
  public ResponseEntity<byte[]> customersExcel() {
    List<List<Object>> rows = new ArrayList<>();
    for (CustomerSummaryDTO c : customerService.getCustomerSummaries()) {
      rows.add(
          List.of(
              c.getFullname(),
              c.getEmail(),
              nn(c.getPhone()),
              String.join(", ", c.getCities()),
              c.getCreatedAt(),
              c.getOrderCount(),
              c.getDeliveredCount(),
              c.getCancelledCount(),
              c.getTotalSpent(),
              c.getStatus() == 1 ? "Bình thường" : "Bị chặn"));
    }
    byte[] bytes =
        excelService.writeTable(
            "Danh sách khách hàng",
            "Kèm số đơn và tổng chi tiêu (hóa đơn giao thành công)",
            List.of(
                "Họ tên",
                "Email",
                "Điện thoại",
                "Thành phố",
                "Ngày tạo tài khoản",
                "Tổng đơn",
                "Giao thành công",
                "Hủy / trả",
                "Tổng chi tiêu",
                "Tình trạng"),
            rows,
            null);
    return file(bytes, "khach-hang-" + stamp() + ".xlsx", XLSX);
  }

  // ===================================================== file Excel mẫu để nhập

  @GetMapping("/template/import-receipt")
  public ResponseEntity<byte[]> importReceiptTemplate() {
    return file(excelImportService.importReceiptTemplate(), "mau-phieu-nhap.xlsx", XLSX);
  }

  @GetMapping("/template/books")
  public ResponseEntity<byte[]> booksTemplate() {
    return file(excelImportService.booksTemplate(), "mau-them-sach.xlsx", XLSX);
  }

  private static final Map<Integer, String> STATUS =
      Map.of(
          -1, "Chờ thanh toán",
          0, "Chờ xác nhận",
          1, "Đã xác nhận",
          2, "Đang giao",
          3, "Giao thành công",
          4, "Đã hủy",
          5, "Trả hàng");

  private static String statusText(Integer status) {
    return STATUS.getOrDefault(status, "");
  }

  private static double nz(Double value) {
    return value == null ? 0 : value;
  }

  private static String nn(String value) {
    return value == null ? "" : value;
  }
}
