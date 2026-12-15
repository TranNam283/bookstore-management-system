package com.bookstore.backend.service;

import com.bookstore.backend.dto.ImportReceiptDTO;
import com.bookstore.backend.dto.ImportReceiptDetailDTO;
import com.bookstore.backend.dto.OrderDTO;
import com.bookstore.backend.dto.OrderDetailDTO;
import com.bookstore.backend.service.InvoiceStatisticsService.PivotRow;
import com.bookstore.backend.service.InvoiceStatisticsService.PivotTable;
import com.lowagie.text.Document;
import com.lowagie.text.DocumentException;
import com.lowagie.text.Element;
import com.lowagie.text.Font;
import com.lowagie.text.PageSize;
import com.lowagie.text.Paragraph;
import com.lowagie.text.Phrase;
import com.lowagie.text.Rectangle;
import com.lowagie.text.pdf.BaseFont;
import com.lowagie.text.pdf.PdfPCell;
import com.lowagie.text.pdf.PdfPTable;
import com.lowagie.text.pdf.PdfWriter;
import java.awt.Color;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.text.DecimalFormat;
import java.text.DecimalFormatSymbols;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import org.springframework.core.io.ClassPathResource;
import org.springframework.stereotype.Service;

/**
 * Lập báo cáo PDF (OpenPDF): báo cáo thống kê dạng bảng chéo, hóa đơn bán hàng, phiếu nhập kho.
 * Dùng font Noto Sans nhúng trong file để hiển thị đúng tiếng Việt.
 */
@Service
public class PdfReportService {

  public static final String STORE_NAME = "NHÀ SÁCH BOOKSTORE";
  private static final DateTimeFormatter DATE_TIME =
      DateTimeFormatter.ofPattern("dd/MM/yyyy HH:mm");
  private static final Color HEADER_BG = new Color(230, 233, 238);
  private static final Color TOTAL_BG = new Color(245, 246, 248);
  private static final Map<Integer, String> ORDER_STATUS =
      Map.of(
          -1, "Chờ thanh toán",
          0, "Chờ xác nhận",
          1, "Đã xác nhận",
          2, "Đang giao",
          3, "Giao thành công",
          4, "Đã hủy",
          5, "Trả hàng",
          6, "Giao thất bại");

  private final BaseFont regular;
  private final BaseFont bold;

  public PdfReportService() {
    this.regular = loadFont("fonts/NotoSans-Regular.ttf");
    this.bold = loadFont("fonts/NotoSans-Bold.ttf");
  }

  private static BaseFont loadFont(String path) {
    try (InputStream in = new ClassPathResource(path).getInputStream()) {
      byte[] bytes = in.readAllBytes();
      return BaseFont.createFont(path, BaseFont.IDENTITY_H, BaseFont.EMBEDDED, true, bytes, null);
    } catch (IOException | DocumentException e) {
      throw new IllegalStateException("Không nạp được font " + path, e);
    }
  }

  private Font font(float size, boolean isBold) {
    return new Font(isBold ? bold : regular, size);
  }

  private static String money(double value) {
    DecimalFormat f = new DecimalFormat("#,##0", DecimalFormatSymbols.getInstance(Locale.GERMANY));
    return f.format(Math.round(value));
  }

  // ===================================================== khung chung

  private interface Body {
    void write(Document doc) throws DocumentException;
  }

  private byte[] build(boolean landscape, Body body) {
    try (ByteArrayOutputStream out = new ByteArrayOutputStream()) {
      Document doc = new Document(landscape ? PageSize.A4.rotate() : PageSize.A4, 36, 36, 36, 36);
      PdfWriter.getInstance(doc, out);
      doc.open();
      body.write(doc);
      doc.close();
      return out.toByteArray();
    } catch (IOException | DocumentException e) {
      throw new IllegalStateException("Không tạo được file PDF: " + e.getMessage(), e);
    }
  }

  private void header(Document doc, String title, String subtitle) throws DocumentException {
    Paragraph store = new Paragraph(STORE_NAME, font(10, true));
    doc.add(store);
    Paragraph t = new Paragraph(title.toUpperCase(new Locale("vi")), font(15, true));
    t.setAlignment(Element.ALIGN_CENTER);
    t.setSpacingBefore(8);
    doc.add(t);
    if (subtitle != null && !subtitle.isBlank()) {
      Paragraph s = new Paragraph(subtitle, font(9.5f, false));
      s.setAlignment(Element.ALIGN_CENTER);
      doc.add(s);
    }
    Paragraph d =
        new Paragraph("Ngày lập: " + LocalDateTime.now().format(DATE_TIME), font(9, false));
    d.setAlignment(Element.ALIGN_CENTER);
    d.setSpacingAfter(10);
    doc.add(d);
  }

  private PdfPCell cell(String text, boolean isBold, int align, Color bg) {
    PdfPCell c = new PdfPCell(new Phrase(text == null ? "" : text, font(9, isBold)));
    c.setHorizontalAlignment(align);
    c.setVerticalAlignment(Element.ALIGN_MIDDLE);
    c.setPadding(4);
    if (bg != null) {
      c.setBackgroundColor(bg);
    }
    return c;
  }

  private void signatures(Document doc, String... roles) throws DocumentException {
    PdfPTable t = new PdfPTable(roles.length);
    t.setWidthPercentage(100);
    t.setSpacingBefore(24);
    for (String role : roles) {
      PdfPCell c = new PdfPCell();
      c.setBorder(Rectangle.NO_BORDER);
      Paragraph p = new Paragraph(role, font(10, true));
      p.setAlignment(Element.ALIGN_CENTER);
      c.addElement(p);
      Paragraph note = new Paragraph("(Ký, ghi rõ họ tên)", font(8.5f, false));
      note.setAlignment(Element.ALIGN_CENTER);
      c.addElement(note);
      t.addCell(c);
    }
    doc.add(t);
  }

  // ===================================================== báo cáo thống kê

  /** Báo cáo thống kê dạng bảng chéo (giống mẫu trên bảng): hàng x cột + cột TC + dòng TC. */
  public byte[] pivotReport(PivotTable table, String preparedBy) {
    int columnCount = table.columns().size() + 2;
    return build(
        columnCount > 7,
        doc -> {
          header(
              doc,
              table.title(),
              table.subtitle()
                  + " - đơn vị: "
                  + ("đ".equals(table.unit()) ? "đồng" : table.unit()));

          PdfPTable t = new PdfPTable(columnCount);
          t.setWidthPercentage(100);
          float[] widths = new float[columnCount];
          widths[0] = 3.2f;
          for (int i = 1; i < columnCount; i++) {
            widths[i] = 1.4f;
          }
          t.setWidths(widths);
          t.setHeaderRows(1);

          t.addCell(cell(table.rowHeader(), true, Element.ALIGN_LEFT, HEADER_BG));
          for (String c : table.columns()) {
            t.addCell(cell(c, true, Element.ALIGN_CENTER, HEADER_BG));
          }
          // bảng không có cột thời gian (thống kê theo khoảng ngày) chỉ có một cột số tiền
          t.addCell(
              cell(
                  table.columns().isEmpty() ? "Số tiền" : "TC",
                  true,
                  Element.ALIGN_CENTER,
                  HEADER_BG));

          for (PivotRow r : table.rows()) {
            t.addCell(cell(r.label(), false, Element.ALIGN_LEFT, null));
            for (Double v : r.values()) {
              t.addCell(cell(money(v), false, Element.ALIGN_RIGHT, null));
            }
            t.addCell(cell(money(r.total()), true, Element.ALIGN_RIGHT, null));
          }
          if (table.showTotalRow()) {
            t.addCell(cell("TC", true, Element.ALIGN_LEFT, TOTAL_BG));
            for (Double v : table.columnTotals()) {
              t.addCell(cell(money(v), true, Element.ALIGN_RIGHT, TOTAL_BG));
            }
            t.addCell(cell(money(table.grandTotal()), true, Element.ALIGN_RIGHT, TOTAL_BG));
          }
          doc.add(t);

          if (table.topByColumn() != null && !table.topByColumn().isEmpty()) {
            Paragraph top = new Paragraph("Dẫn đầu từng cột:", font(9.5f, true));
            top.setSpacingBefore(8);
            doc.add(top);
            for (Map<String, Object> m : table.topByColumn()) {
              doc.add(
                  new Paragraph(
                      "• "
                          + m.get("column")
                          + ": "
                          + m.get("label")
                          + " - "
                          + money(((Number) m.get("value")).doubleValue()),
                      font(9, false)));
            }
          }

          Paragraph by =
              new Paragraph(
                  "Người lập báo cáo: " + (preparedBy == null ? "" : preparedBy),
                  font(9.5f, false));
          by.setSpacingBefore(10);
          doc.add(by);
          signatures(doc, "Người lập báo cáo", "Quản lý cửa hàng");
        });
  }

  // ===================================================== hóa đơn bán hàng

  /**
   * Hóa đơn bán hàng: thông tin khách, từng món (SL x đơn giá - giảm), voucher, tổng thanh toán.
   */
  public byte[] invoice(OrderDTO o) {
    return build(
        false,
        doc -> {
          header(doc, "Hóa đơn bán hàng", "Mã hóa đơn: " + o.getOrderCode());

          PdfPTable info = new PdfPTable(2);
          info.setWidthPercentage(100);
          info.setWidths(new float[] {1, 1});
          addInfo(info, "Khách hàng", o.getFullname());
          addInfo(
              info, "Ngày đặt", o.getCreatedAt() == null ? "" : o.getCreatedAt().format(DATE_TIME));
          addInfo(info, "Điện thoại", o.getPhone());
          addInfo(info, "Trạng thái", ORDER_STATUS.getOrDefault(o.getStatus(), ""));
          addInfo(
              info,
              "Địa chỉ",
              String.join(", ", nn(o.getSpeaddress()), nn(o.getWard()), nn(o.getCity())));
          addInfo(
              info,
              "Thanh toán",
              "cod".equalsIgnoreCase(o.getPaymethod()) ? "COD (tiền mặt)" : "Ví MoMo");
          addInfo(info, "Email tài khoản", nn(o.getAccountEmail()));
          addInfo(info, "Nhân viên xác nhận", nn(o.getStaffName()));
          info.setSpacingAfter(10);
          doc.add(info);

          PdfPTable t = new PdfPTable(6);
          t.setWidthPercentage(100);
          t.setWidths(new float[] {0.6f, 5, 0.9f, 1.6f, 1.6f, 1.8f});
          t.setHeaderRows(1);
          for (String h :
              List.of("STT", "Tên sách", "SL", "Đơn giá", "Giảm / cuốn", "Thành tiền")) {
            t.addCell(cell(h, true, Element.ALIGN_CENTER, HEADER_BG));
          }
          int i = 1;
          List<OrderDetailDTO> items = o.getItems() == null ? List.of() : o.getItems();
          for (OrderDetailDTO it : items) {
            t.addCell(cell(String.valueOf(i++), false, Element.ALIGN_CENTER, null));
            String title =
                it.getTitle()
                    + (it.getPromotionName() != null ? "\nKM: " + it.getPromotionName() : "");
            t.addCell(cell(title, false, Element.ALIGN_LEFT, null));
            t.addCell(cell(String.valueOf(it.getQuantity()), false, Element.ALIGN_CENTER, null));
            t.addCell(cell(money(nz(it.getPrice())), false, Element.ALIGN_RIGHT, null));
            t.addCell(cell(money(nz(it.getDiscount())), false, Element.ALIGN_RIGHT, null));
            t.addCell(cell(money(nz(it.getLineTotal())), false, Element.ALIGN_RIGHT, null));
          }
          addTotal(t, "Tiền hàng (trước giảm)", nz(o.getSubtotal()), false);
          addTotal(t, "Giảm giá sản phẩm (khuyến mãi)", -nz(o.getDiscountTotal()), false);
          if (nz(o.getOrderDiscount()) > 0) {
            addTotal(
                t,
                "Khuyến mãi hóa đơn"
                    + (o.getOrderPromotionName() != null ? ": " + o.getOrderPromotionName() : ""),
                -nz(o.getOrderDiscount()),
                false);
          }
          if (o.getVoucherCode() != null) {
            addTotal(t, "Voucher " + o.getVoucherCode(), -nz(o.getVoucherDiscount()), false);
          }
          addTotal(t, "TỔNG THANH TOÁN", nz(o.getTotal()), true);
          doc.add(t);

          signatures(doc, "Người mua hàng", "Người bán hàng");
        });
  }

  private void addInfo(PdfPTable t, String label, String value) {
    PdfPCell c = new PdfPCell();
    c.setBorder(Rectangle.NO_BORDER);
    Paragraph p = new Paragraph();
    p.add(new Phrase(label + ": ", font(9.5f, true)));
    p.add(new Phrase(value == null ? "" : value, font(9.5f, false)));
    c.addElement(p);
    t.addCell(c);
  }

  private void addTotal(PdfPTable t, String label, double value, boolean strong) {
    PdfPCell l = cell(label, strong, Element.ALIGN_RIGHT, strong ? TOTAL_BG : null);
    l.setColspan(t.getNumberOfColumns() - 1);
    t.addCell(l);
    t.addCell(cell(money(value), strong, Element.ALIGN_RIGHT, strong ? TOTAL_BG : null));
  }

  // ===================================================== phiếu nhập

  /** Phiếu nhập kho: nhà cung cấp, nhân viên lập, từng sách (SL x giá nhập), tổng tiền. */
  public byte[] importReceipt(ImportReceiptDTO r) {
    return build(
        false,
        doc -> {
          header(doc, "Phiếu nhập kho", "Mã phiếu: " + r.getReceiptCode());
          PdfPTable info = new PdfPTable(2);
          info.setWidthPercentage(100);
          addInfo(info, "Nhà cung cấp", nn(r.getSupplierName()));
          addInfo(
              info,
              "Ngày nhập",
              r.getCreatedAt() == null ? "" : r.getCreatedAt().format(DATE_TIME));
          addInfo(info, "Nhà xuất bản", nn(r.getPublisherName()));
          addInfo(info, "Nhân viên lập", nn(r.getStaffName()));
          addInfo(
              info,
              "Trạng thái",
              r.getStatus() != null && r.getStatus() == 0
                  ? "Đã hủy - " + nn(r.getCancelReason())
                  : "Hoàn tất");
          addInfo(info, "Ghi chú", nn(r.getNote()));
          info.setSpacingAfter(10);
          doc.add(info);

          PdfPTable t = new PdfPTable(5);
          t.setWidthPercentage(100);
          t.setWidths(new float[] {0.6f, 5.5f, 1, 1.8f, 2});
          t.setHeaderRows(1);
          for (String h : List.of("STT", "Tên sách", "SL", "Giá nhập", "Thành tiền")) {
            t.addCell(cell(h, true, Element.ALIGN_CENTER, HEADER_BG));
          }
          int i = 1;
          List<ImportReceiptDetailDTO> items = r.getItems() == null ? List.of() : r.getItems();
          for (ImportReceiptDetailDTO it : items) {
            t.addCell(cell(String.valueOf(i++), false, Element.ALIGN_CENTER, null));
            t.addCell(cell(it.getTitle(), false, Element.ALIGN_LEFT, null));
            t.addCell(cell(String.valueOf(it.getQuantity()), false, Element.ALIGN_CENTER, null));
            t.addCell(cell(money(nz(it.getImportPrice())), false, Element.ALIGN_RIGHT, null));
            t.addCell(cell(money(nz(it.getLineTotal())), false, Element.ALIGN_RIGHT, null));
          }
          addTotal(
              t,
              "TỔNG CỘNG (" + (r.getTotalQuantity() == null ? 0 : r.getTotalQuantity()) + " cuốn)",
              nz(r.getTotalAmount()),
              true);
          doc.add(t);
          signatures(doc, "Người lập phiếu", "Thủ kho", "Đại diện nhà cung cấp");
        });
  }

  private static double nz(Double value) {
    return value == null ? 0 : value;
  }

  private static String nn(String value) {
    return value == null ? "" : value;
  }
}
