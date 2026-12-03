package com.bookstore.backend.service;

import com.bookstore.backend.dto.BookDTO;
import com.bookstore.backend.entities.Author;
import com.bookstore.backend.entities.Book;
import com.bookstore.backend.entities.Category;
import com.bookstore.backend.entities.Publisher;
import com.bookstore.backend.repository.AuthorRepository;
import com.bookstore.backend.repository.CategoryRepository;
import com.bookstore.backend.repository.PublisherRepository;
import com.bookstore.backend.utils.AdvancedFilter;
import java.io.IOException;
import java.io.InputStream;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Function;
import java.util.stream.Collectors;
import org.springframework.stereotype.Service;
import org.springframework.web.multipart.MultipartFile;

/**
 * Đọc file Excel nghiệp vụ: (1) các dòng phiếu nhập để điền sẵn form lập phiếu, (2) thêm hàng loạt
 * sách mới. Mỗi dòng lỗi được báo lại kèm số dòng trong file.
 */
@Service
public class ExcelImportService {

  public static final List<String> IMPORT_RECEIPT_HEADERS =
      List.of("Mã sách (ID) hoặc Tên sách", "Số lượng", "Giá nhập / cuốn");

  public static final List<String> BOOK_HEADERS =
      List.of(
          "Tên sách",
          "Tác giả",
          "Nhà xuất bản",
          "Thể loại",
          "Giá bán",
          "Giảm giá / cuốn",
          "Tồn kho",
          "Số trang",
          "Ngày xuất bản (yyyy-MM-dd)",
          "Khối lượng (gram)",
          "Rộng (cm)",
          "Dài (cm)",
          "Dày (cm)",
          "Mô tả");

  private final ExcelService excelService;
  private final BookService bookService;
  private final AuthorRepository authorRepository;
  private final PublisherRepository publisherRepository;
  private final CategoryRepository categoryRepository;

  public ExcelImportService(
      ExcelService excelService,
      BookService bookService,
      AuthorRepository authorRepository,
      PublisherRepository publisherRepository,
      CategoryRepository categoryRepository) {
    this.excelService = excelService;
    this.bookService = bookService;
    this.authorRepository = authorRepository;
    this.publisherRepository = publisherRepository;
    this.categoryRepository = categoryRepository;
  }

  private List<List<String>> readRows(MultipartFile file) {
    if (file == null || file.isEmpty()) {
      throw new IllegalArgumentException("Hãy chọn file Excel (.xls hoặc .xlsx)");
    }
    try (InputStream in = file.getInputStream()) {
      return excelService.read(in);
    } catch (IOException e) {
      throw new IllegalArgumentException("Không đọc được file: " + e.getMessage(), e);
    }
  }

  /**
   * Vị trí dòng tiêu đề cột: dòng có ô đầu tiên trùng tên cột đầu của mẫu (file mẫu có dòng tiêu đề
   * và mô tả phía trên). Không thấy thì coi dòng không trống đầu tiên là tiêu đề cột.
   */
  private static int headerIndex(List<List<String>> rows, String firstHeader) {
    String expected = AdvancedFilter.normalize(firstHeader);
    int firstNonEmpty = -1;
    for (int i = 0; i < rows.size(); i++) {
      if (rows.get(i).isEmpty()) {
        continue;
      }
      if (firstNonEmpty < 0) {
        firstNonEmpty = i;
      }
      if (AdvancedFilter.normalize(rows.get(i).get(0)).equals(expected)) {
        return i;
      }
    }
    if (firstNonEmpty < 0) {
      throw new IllegalArgumentException("File Excel không có dữ liệu");
    }
    return firstNonEmpty;
  }

  /** Dòng dữ liệu: không trống và không phải dòng ghi chú cuối file ("Ngày lập: ..."). */
  private static boolean isDataRow(List<String> row) {
    return !row.isEmpty() && !row.get(0).startsWith("Ngày lập");
  }

  private static String col(List<String> row, int index) {
    return index < row.size() ? row.get(index).trim() : "";
  }

  private static Map<String, Object> error(int rowNumber, String message) {
    Map<String, Object> m = new LinkedHashMap<>();
    m.put("row", rowNumber);
    m.put("message", message);
    return m;
  }

  // ===================================================== phiếu nhập

  /**
   * Đọc các dòng phiếu nhập: cột A = mã sách (id) hoặc tên sách, cột B = số lượng, cột C = giá
   * nhập. Dòng 1 là tiêu đề cột. Khớp tên sách không phân biệt hoa thường / dấu.
   */
  public Map<String, Object> parseImportReceipt(MultipartFile file) {
    List<List<String>> rows = readRows(file);
    List<BookDTO> books = bookService.getCachedBooks();
    Map<String, BookDTO> byId =
        books.stream().collect(Collectors.toMap(BookDTO::getId, Function.identity(), (a, b) -> a));
    Map<String, BookDTO> byTitle =
        books.stream()
            .collect(
                Collectors.toMap(
                    b -> AdvancedFilter.normalize(b.getTitle()), Function.identity(), (a, b) -> a));

    List<Map<String, Object>> lines = new ArrayList<>();
    List<Map<String, Object>> errors = new ArrayList<>();
    for (int i = headerIndex(rows, IMPORT_RECEIPT_HEADERS.get(0)) + 1; i < rows.size(); i++) {
      int rowNumber = i + 1; // số dòng trong Excel
      List<String> row = rows.get(i);
      if (!isDataRow(row)) {
        continue;
      }
      String key = col(row, 0);
      BookDTO book = byId.get(key);
      if (book == null) {
        book = byTitle.get(AdvancedFilter.normalize(key));
      }
      if (book == null) {
        errors.add(error(rowNumber, "Không tìm thấy sách \"" + key + "\""));
        continue;
      }
      Integer quantity = parseInt(col(row, 1));
      Double price = parseDouble(col(row, 2));
      if (quantity == null || quantity <= 0) {
        errors.add(error(rowNumber, "Số lượng phải là số nguyên > 0"));
        continue;
      }
      if (price == null || price <= 0) {
        errors.add(error(rowNumber, "Giá nhập phải là số > 0"));
        continue;
      }
      Map<String, Object> line = new LinkedHashMap<>();
      line.put("row", rowNumber);
      line.put("bookId", book.getId());
      line.put("title", book.getTitle());
      line.put("stock", book.getStock());
      line.put("sellPrice", book.getPrice());
      line.put("quantity", quantity);
      line.put("importPrice", price);
      line.put("lineTotal", quantity * price);
      lines.add(line);
    }
    Map<String, Object> result = new LinkedHashMap<>();
    if (lines.isEmpty() && errors.isEmpty()) {
      throw new IllegalArgumentException("File không có dòng dữ liệu nào dưới dòng tiêu đề cột");
    }
    result.put("lines", lines);
    result.put("errors", errors);
    result.put("totalQuantity", lines.stream().mapToInt(l -> (Integer) l.get("quantity")).sum());
    result.put("totalAmount", lines.stream().mapToDouble(l -> (Double) l.get("lineTotal")).sum());
    return result;
  }

  // ===================================================== thêm sách hàng loạt

  /** Thêm sách từ file theo mẫu {@link #BOOK_HEADERS}; dòng lỗi được bỏ qua và báo lại. */
  public Map<String, Object> importBooks(MultipartFile file) {
    List<List<String>> rows = readRows(file);
    Map<String, Author> authors =
        authorRepository.findAll().stream()
            .collect(
                Collectors.toMap(
                    a -> AdvancedFilter.normalize(a.getFullname()),
                    Function.identity(),
                    (a, b) -> a));
    Map<String, Publisher> publishers =
        publisherRepository.findAll().stream()
            .collect(
                Collectors.toMap(
                    p -> AdvancedFilter.normalize(p.getName()), Function.identity(), (a, b) -> a));
    Map<String, Category> categories =
        categoryRepository.findAll().stream()
            .collect(
                Collectors.toMap(
                    c -> AdvancedFilter.normalize(c.getName()), Function.identity(), (a, b) -> a));

    List<Map<String, Object>> created = new ArrayList<>();
    List<Map<String, Object>> errors = new ArrayList<>();
    for (int i = headerIndex(rows, BOOK_HEADERS.get(0)) + 1; i < rows.size(); i++) {
      int rowNumber = i + 1; // số dòng trong Excel
      List<String> row = rows.get(i);
      if (!isDataRow(row)) {
        continue;
      }
      try {
        Author author = authors.get(AdvancedFilter.normalize(col(row, 1)));
        Publisher publisher = publishers.get(AdvancedFilter.normalize(col(row, 2)));
        Category category = categories.get(AdvancedFilter.normalize(col(row, 3)));
        if (col(row, 0).isBlank()) {
          throw new IllegalArgumentException("Thiếu tên sách");
        }
        if (author == null) {
          throw new IllegalArgumentException("Không tìm thấy tác giả \"" + col(row, 1) + "\"");
        }
        if (publisher == null) {
          throw new IllegalArgumentException("Không tìm thấy nhà xuất bản \"" + col(row, 2) + "\"");
        }
        if (category == null) {
          throw new IllegalArgumentException("Không tìm thấy thể loại \"" + col(row, 3) + "\"");
        }
        Book book =
            Book.builder()
                .title(col(row, 0))
                .author(author)
                .publisher(publisher)
                .category(category)
                .price(parseDouble(col(row, 4)))
                .discount(orZero(parseDouble(col(row, 5))))
                .stock(parseInt(col(row, 6)))
                .numberOfPages(parseInt(col(row, 7)))
                .publicationDate(parseDate(col(row, 8)))
                .weight(parseDouble(col(row, 9)))
                .width(parseDouble(col(row, 10)))
                .length(parseDouble(col(row, 11)))
                .thickness(parseDouble(col(row, 12)))
                .description(col(row, 13).isBlank() ? col(row, 0) : col(row, 13))
                .status(1)
                .createdAt(LocalDateTime.now())
                .build();
        Book saved = bookService.createBook(book, List.of());
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("row", rowNumber);
        m.put("id", saved.getId());
        m.put("title", saved.getTitle());
        created.add(m);
      } catch (RuntimeException e) {
        errors.add(error(rowNumber, e.getMessage()));
      }
    }
    Map<String, Object> result = new LinkedHashMap<>();
    result.put("created", created);
    result.put("errors", errors);
    return result;
  }

  // ===================================================== file mẫu

  public byte[] importReceiptTemplate() {
    List<List<Object>> rows = new ArrayList<>();
    bookService.getCachedBooks().stream()
        .limit(2)
        .forEach(b -> rows.add(List.of(b.getTitle(), 10, Math.round(b.getPrice() * 0.65))));
    return excelService.writeTable(
        "Mẫu nhập phiếu nhập kho",
        "Cột A: mã sách (ID) hoặc tên sách đúng như trong hệ thống; cột B: số lượng; cột C: giá"
            + " nhập / cuốn. Xóa 2 dòng ví dụ và điền dữ liệu từ dòng 5.",
        IMPORT_RECEIPT_HEADERS,
        rows,
        null);
  }

  public byte[] booksTemplate() {
    List<Object> sample =
        List.of(
            "Sách mẫu nhập từ Excel",
            "Nguyễn Nhật Ánh",
            "NXB Trẻ",
            "Tiểu thuyết",
            120000,
            0,
            20,
            250,
            LocalDate.now().minusYears(1).toString(),
            300,
            13,
            20,
            1.5,
            "Mô tả ngắn");
    return excelService.writeTable(
        "Mẫu thêm sách từ Excel",
        "Tác giả, nhà xuất bản, thể loại phải có sẵn trong hệ thống. Dữ liệu điền từ dòng 5.",
        BOOK_HEADERS,
        List.of(sample),
        null);
  }

  // ===================================================== tiện ích

  private static Integer parseInt(String value) {
    try {
      return value.isBlank() ? null : (int) Double.parseDouble(value.replace(",", ""));
    } catch (NumberFormatException e) {
      return null;
    }
  }

  private static Double parseDouble(String value) {
    try {
      return value.isBlank() ? null : Double.parseDouble(value.replace(",", ""));
    } catch (NumberFormatException e) {
      return null;
    }
  }

  private static double orZero(Double value) {
    return value == null ? 0 : value;
  }

  private static LocalDate parseDate(String value) {
    try {
      return value.isBlank() ? null : LocalDate.parse(value);
    } catch (RuntimeException e) {
      throw new IllegalArgumentException("Ngày xuất bản phải dạng yyyy-MM-dd: " + value);
    }
  }
}
