package com.bookstore.backend.service;

import com.bookstore.backend.service.InvoiceStatisticsService.PivotRow;
import com.bookstore.backend.service.InvoiceStatisticsService.PivotTable;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.List;
import org.apache.poi.ss.usermodel.BorderStyle;
import org.apache.poi.ss.usermodel.Cell;
import org.apache.poi.ss.usermodel.CellStyle;
import org.apache.poi.ss.usermodel.CellType;
import org.apache.poi.ss.usermodel.DataFormatter;
import org.apache.poi.ss.usermodel.DateUtil;
import org.apache.poi.ss.usermodel.FillPatternType;
import org.apache.poi.ss.usermodel.Font;
import org.apache.poi.ss.usermodel.IndexedColors;
import org.apache.poi.ss.usermodel.Row;
import org.apache.poi.ss.usermodel.Sheet;
import org.apache.poi.ss.usermodel.Workbook;
import org.apache.poi.ss.usermodel.WorkbookFactory;
import org.apache.poi.ss.util.CellRangeAddress;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;
import org.springframework.stereotype.Service;

/** Đọc / ghi file Excel (Apache POI): đọc được cả .xls và .xlsx, ghi ra .xlsx. */
@Service
public class ExcelService {

  private static final DateTimeFormatter DATE_TIME =
      DateTimeFormatter.ofPattern("dd/MM/yyyy HH:mm");

  // ===================================================== ghi

  /** Ghi bảng thống kê dạng bảng chéo: tiêu đề, hàng x cột, cột TC, dòng TC. */
  public byte[] writePivot(PivotTable table) {
    List<String> headers = new ArrayList<>();
    headers.add(table.rowHeader());
    headers.addAll(table.columns());
    // bảng không có cột thời gian (thống kê theo khoảng ngày) chỉ có một cột số tiền
    headers.add(table.columns().isEmpty() ? "Số tiền" : "TC");

    List<List<Object>> rows = new ArrayList<>();
    for (PivotRow r : table.rows()) {
      List<Object> row = new ArrayList<>();
      row.add(r.label());
      row.addAll(r.values());
      row.add(r.total());
      rows.add(row);
    }
    List<Object> total = null;
    if (table.showTotalRow()) {
      total = new ArrayList<>();
      total.add("TC");
      total.addAll(table.columnTotals());
      total.add(table.grandTotal());
    }
    String subtitle =
        table.subtitle() + " (đơn vị: " + ("đ".equals(table.unit()) ? "đồng" : table.unit()) + ")";
    return writeTable(table.title(), subtitle, headers, rows, total);
  }

  /**
   * Ghi một bảng ra file .xlsx: dòng tiêu đề, dòng mô tả, dòng tiêu đề cột, dữ liệu, dòng tổng (nếu
   * có). Số được định dạng #,##0; ngày dd/MM/yyyy HH:mm.
   */
  public byte[] writeTable(
      String title,
      String subtitle,
      List<String> headers,
      List<List<Object>> rows,
      List<Object> totalRow) {
    try (Workbook wb = new XSSFWorkbook();
        ByteArrayOutputStream out = new ByteArrayOutputStream()) {
      Sheet sheet = wb.createSheet("Bao cao");
      Styles st = new Styles(wb);

      Row titleRow = sheet.createRow(0);
      Cell titleCell = titleRow.createCell(0);
      titleCell.setCellValue(title);
      titleCell.setCellStyle(st.title);
      sheet.addMergedRegion(new CellRangeAddress(0, 0, 0, Math.max(0, headers.size() - 1)));

      Row subRow = sheet.createRow(1);
      subRow.createCell(0).setCellValue(subtitle == null ? "" : subtitle);
      subRow.getCell(0).setCellStyle(st.note);
      sheet.addMergedRegion(new CellRangeAddress(1, 1, 0, Math.max(0, headers.size() - 1)));

      Row headerRow = sheet.createRow(3);
      for (int c = 0; c < headers.size(); c++) {
        Cell cell = headerRow.createCell(c);
        cell.setCellValue(headers.get(c));
        cell.setCellStyle(st.header);
      }

      int r = 4;
      for (List<Object> values : rows) {
        writeRow(sheet.createRow(r++), values, st, false);
      }
      if (totalRow != null) {
        writeRow(sheet.createRow(r++), totalRow, st, true);
      }

      Row footer = sheet.createRow(r + 1);
      footer.createCell(0).setCellValue("Ngày lập: " + LocalDateTime.now().format(DATE_TIME));
      footer.getCell(0).setCellStyle(st.note);

      sheet.createFreezePane(1, 4);
      for (int c = 0; c < headers.size(); c++) {
        sheet.autoSizeColumn(c);
        sheet.setColumnWidth(c, Math.min(sheet.getColumnWidth(c) + 512, 60 * 256));
      }
      wb.write(out);
      return out.toByteArray();
    } catch (IOException e) {
      throw new IllegalStateException("Không tạo được file Excel: " + e.getMessage(), e);
    }
  }

  private static void writeRow(Row row, List<Object> values, Styles st, boolean bold) {
    for (int c = 0; c < values.size(); c++) {
      Cell cell = row.createCell(c);
      Object v = values.get(c);
      if (v instanceof Number n) {
        cell.setCellValue(n.doubleValue());
        cell.setCellStyle(bold ? st.numberBold : st.number);
      } else if (v instanceof LocalDateTime t) {
        cell.setCellValue(t.format(DATE_TIME));
        cell.setCellStyle(bold ? st.textBold : st.text);
      } else {
        cell.setCellValue(v == null ? "" : String.valueOf(v));
        cell.setCellStyle(bold ? st.textBold : st.text);
      }
    }
  }

  /** Các kiểu ô dùng chung trong 1 workbook. */
  private static final class Styles {
    final CellStyle title;
    final CellStyle note;
    final CellStyle header;
    final CellStyle text;
    final CellStyle textBold;
    final CellStyle number;
    final CellStyle numberBold;

    Styles(Workbook wb) {
      Font titleFont = wb.createFont();
      titleFont.setBold(true);
      titleFont.setFontHeightInPoints((short) 14);
      Font bold = wb.createFont();
      bold.setBold(true);
      Font italic = wb.createFont();
      italic.setItalic(true);
      italic.setColor(IndexedColors.GREY_50_PERCENT.getIndex());

      title = wb.createCellStyle();
      title.setFont(titleFont);
      note = wb.createCellStyle();
      note.setFont(italic);

      header = bordered(wb);
      header.setFont(bold);
      header.setFillForegroundColor(IndexedColors.GREY_25_PERCENT.getIndex());
      header.setFillPattern(FillPatternType.SOLID_FOREGROUND);

      text = bordered(wb);
      textBold = bordered(wb);
      textBold.setFont(bold);

      short fmt = wb.createDataFormat().getFormat("#,##0");
      number = bordered(wb);
      number.setDataFormat(fmt);
      numberBold = bordered(wb);
      numberBold.setDataFormat(fmt);
      numberBold.setFont(bold);
    }

    private static CellStyle bordered(Workbook wb) {
      CellStyle s = wb.createCellStyle();
      s.setBorderTop(BorderStyle.THIN);
      s.setBorderBottom(BorderStyle.THIN);
      s.setBorderLeft(BorderStyle.THIN);
      s.setBorderRight(BorderStyle.THIN);
      return s;
    }
  }

  // ===================================================== đọc

  /**
   * Đọc sheet đầu tiên của file Excel (.xls hoặc .xlsx). Phần tử thứ i là dòng i + 1 trong Excel
   * (dòng trống là danh sách rỗng). Số giữ nguyên (150000, không thành 150,000), ngày yyyy-MM-dd.
   */
  public List<List<String>> read(InputStream input) {
    try (Workbook wb = WorkbookFactory.create(input)) {
      Sheet sheet = wb.getSheetAt(0);
      DataFormatter formatter = new DataFormatter();
      List<List<String>> rows = new ArrayList<>();
      for (int r = 0; r <= sheet.getLastRowNum(); r++) {
        Row row = sheet.getRow(r);
        List<String> values = new ArrayList<>();
        boolean empty = true;
        for (int c = 0; row != null && c < Math.max(0, row.getLastCellNum()); c++) {
          String value = cellText(row.getCell(c), formatter);
          values.add(value);
          if (!value.isBlank()) {
            empty = false;
          }
        }
        rows.add(empty ? List.of() : values);
      }
      return rows;
    } catch (IOException | RuntimeException e) {
      throw new IllegalArgumentException(
          "Không đọc được file Excel (chỉ nhận .xls hoặc .xlsx): " + e.getMessage(), e);
    }
  }

  private static String cellText(Cell cell, DataFormatter formatter) {
    if (cell == null) {
      return "";
    }
    CellType type =
        cell.getCellType() == CellType.FORMULA
            ? cell.getCachedFormulaResultType()
            : cell.getCellType();
    return switch (type) {
      case NUMERIC -> {
        if (DateUtil.isCellDateFormatted(cell)) {
          LocalDate date = cell.getLocalDateTimeCellValue().toLocalDate();
          yield date.toString();
        }
        yield BigDecimal.valueOf(cell.getNumericCellValue()).stripTrailingZeros().toPlainString();
      }
      case STRING -> cell.getStringCellValue().trim();
      case BOOLEAN -> String.valueOf(cell.getBooleanCellValue());
      default -> formatter.formatCellValue(cell).trim();
    };
  }
}
