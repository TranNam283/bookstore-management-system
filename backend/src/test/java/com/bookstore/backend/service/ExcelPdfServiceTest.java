package com.bookstore.backend.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.when;

import com.bookstore.backend.dto.BookDTO;
import com.bookstore.backend.dto.ImportReceiptDTO;
import com.bookstore.backend.dto.ImportReceiptDetailDTO;
import com.bookstore.backend.dto.OrderDTO;
import com.bookstore.backend.dto.OrderDetailDTO;
import com.bookstore.backend.repository.AuthorRepository;
import com.bookstore.backend.repository.CategoryRepository;
import com.bookstore.backend.repository.PublisherRepository;
import com.bookstore.backend.service.InvoiceStatisticsService.PivotRow;
import com.bookstore.backend.service.InvoiceStatisticsService.PivotTable;
import java.io.ByteArrayInputStream;
import java.nio.charset.StandardCharsets;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.mockito.junit.jupiter.MockitoSettings;
import org.mockito.quality.Strictness;
import org.springframework.mock.web.MockMultipartFile;

/** Đọc / ghi Excel và xuất PDF. */
@ExtendWith(MockitoExtension.class)
@MockitoSettings(strictness = Strictness.LENIENT)
class ExcelPdfServiceTest {

  @Mock private BookService bookService;
  @Mock private AuthorRepository authorRepository;
  @Mock private PublisherRepository publisherRepository;
  @Mock private CategoryRepository categoryRepository;

  private final ExcelService excelService = new ExcelService();
  private final PdfReportService pdfReportService = new PdfReportService();

  private static PivotTable sampleTable() {
    return new PivotTable(
        "staff",
        "Thống kê tổng tiền hóa đơn theo nhân viên và năm",
        "Năm 2025 - 2026",
        "Nhân viên",
        "đ",
        List.of("2025", "2026"),
        List.of(
            new PivotRow("s1", "Nguyễn Thị Lan", List.of(1_000_000d, 2_000_000d), 3_000_000d),
            new PivotRow("s2", "Trần Văn Minh", List.of(500_000d, 0d), 500_000d)),
        List.of(1_500_000d, 2_000_000d),
        3_500_000d,
        true,
        List.of(Map.of("column", "2025", "label", "Nguyễn Thị Lan", "value", 1_000_000d)));
  }

  // Ghi bảng chéo ra .xlsx rồi đọc lại: đúng tiêu đề cột, số không bị định dạng thành chuỗi
  @Test
  void writePivot_thenRead_shouldKeepValues() {
    byte[] bytes = excelService.writePivot(sampleTable());
    List<List<String>> rows = excelService.read(new ByteArrayInputStream(bytes));

    assertEquals("Thống kê tổng tiền hóa đơn theo nhân viên và năm", rows.get(0).get(0));
    assertEquals(List.of("Nhân viên", "2025", "2026", "TC"), rows.get(3));
    assertEquals(List.of("Nguyễn Thị Lan", "1000000", "2000000", "3000000"), rows.get(4));
    assertEquals(List.of("TC", "1500000", "2000000", "3500000"), rows.get(6));
  }

  // Đọc file phiếu nhập: tìm dòng tiêu đề cột, khớp sách theo tên (không phân biệt dấu), báo dòng
  // lỗi
  @Test
  void parseImportReceipt_shouldMatchBooksAndReportErrors() {
    BookDTO book = new BookDTO();
    book.setId("b1");
    book.setTitle("Mẹ Làm Gì Có Ước Mơ");
    book.setPrice(72000);
    book.setStock(21);
    when(bookService.getCachedBooks()).thenReturn(List.of(book));

    List<List<Object>> rows = new ArrayList<>();
    rows.add(List.of("me lam gi co uoc mo", 10, 45000));
    rows.add(List.of("Sách không có", 2, 1000));
    rows.add(List.of("b1", 0, 1000));
    byte[] file =
        excelService.writeTable(
            "Mẫu nhập phiếu nhập kho",
            "ghi chú",
            ExcelImportService.IMPORT_RECEIPT_HEADERS,
            rows,
            null);

    ExcelImportService importService =
        new ExcelImportService(
            excelService, bookService, authorRepository, publisherRepository, categoryRepository);
    Map<String, Object> result =
        importService.parseImportReceipt(
            new MockMultipartFile("file", "phieu-nhap.xlsx", null, file));

    @SuppressWarnings("unchecked")
    List<Map<String, Object>> lines = (List<Map<String, Object>>) result.get("lines");
    @SuppressWarnings("unchecked")
    List<Map<String, Object>> errors = (List<Map<String, Object>>) result.get("errors");
    assertEquals(1, lines.size());
    assertEquals("b1", lines.get(0).get("bookId"));
    assertEquals(10, lines.get(0).get("quantity"));
    assertEquals(450000d, result.get("totalAmount"));
    assertEquals(2, errors.size());
    assertEquals(6, errors.get(0).get("row")); // dòng 6 trong Excel
    assertEquals(7, errors.get(1).get("row"));
  }

  private static boolean isPdf(byte[] bytes) {
    return new String(bytes, 0, 5, StandardCharsets.US_ASCII).equals("%PDF-");
  }

  @Test
  void pdfReports_shouldProducePdfFiles() {
    assertTrue(isPdf(pdfReportService.pivotReport(sampleTable(), "Võ Minh Quân")));

    OrderDetailDTO item =
        OrderDetailDTO.builder()
            .title("Harry Potter")
            .quantity(2)
            .price(200000d)
            .discount(30000d)
            .lineTotal(340000d)
            .promotionName("Giáng sinh an lành")
            .build();
    OrderDTO order =
        OrderDTO.builder()
            .orderCode("ABC123")
            .fullname("Nguyễn Văn A")
            .phone("0901234567")
            .city("Hồ Chí Minh")
            .paymethod("cod")
            .status(3)
            .createdAt(LocalDateTime.of(2026, 12, 1, 9, 0))
            .subtotal(400000d)
            .discountTotal(60000d)
            .voucherCode("SALE50K")
            .voucherDiscount(50000d)
            .total(290000d)
            .items(List.of(item))
            .build();
    assertTrue(isPdf(pdfReportService.invoice(order)));

    ImportReceiptDTO receipt =
        ImportReceiptDTO.builder()
            .receiptCode("PN000001")
            .supplierName("Công ty Phát hành sách")
            .createdAt(LocalDateTime.of(2026, 12, 1, 9, 0))
            .totalQuantity(10)
            .totalAmount(450000d)
            .items(
                List.of(
                    ImportReceiptDetailDTO.builder()
                        .title("Mẹ Làm Gì Có Ước Mơ")
                        .quantity(10)
                        .importPrice(45000d)
                        .lineTotal(450000d)
                        .build()))
            .build();
    assertTrue(isPdf(pdfReportService.importReceipt(receipt)));
  }
}
