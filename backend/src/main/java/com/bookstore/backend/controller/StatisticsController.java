package com.bookstore.backend.controller;

import com.bookstore.backend.service.InvoiceStatisticsService;
import com.bookstore.backend.service.StatisticsService;
import com.bookstore.backend.service.StatisticsService.GroupBy;
import java.time.LocalDate;
import java.util.Map;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.CrossOrigin;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/** Các bảng thống kê kinh doanh (tính trên dữ liệu RAM). */
@RestController
@RequestMapping("/api/statistics")
@CrossOrigin(origins = "*")
public class StatisticsController {

  private final StatisticsService statisticsService;
  private final InvoiceStatisticsService invoiceStatisticsService;

  public StatisticsController(
      StatisticsService statisticsService, InvoiceStatisticsService invoiceStatisticsService) {
    this.statisticsService = statisticsService;
    this.invoiceStatisticsService = invoiceStatisticsService;
  }

  // top sách + thể loại bán chạy của 1 kỳ (ngày / tuần / tháng / quý / năm chứa ngày date)
  // hoặc của khoảng from - to; kèm số liệu kỳ liền trước để so sánh
  @GetMapping("/top-books")
  public ResponseEntity<Map<String, Object>> topBooks(
      @RequestParam(defaultValue = "month") String period,
      @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate date,
      @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate from,
      @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate to,
      @RequestParam(defaultValue = "10") int limit,
      @RequestParam(defaultValue = "false") boolean deliveredOnly) {
    return ResponseEntity.ok(
        statisticsService.getTopBooks(GroupBy.from(period), date, from, to, limit, deliveredOnly));
  }

  // bảng thống kê theo mẫu (bảng chéo hàng x cột, cột TC, dòng TC):
  //  finance  : tổng thu / tổng chi / lợi nhuận x tháng / quý của 1 năm, x các năm,
  //             hoặc từ ngày fromDate đến ngày toDate (by=range)
  //  staff    : nhân viên x năm
  //  product  : sản phẩm x quý (top quý), measure = amount | quantity
  //  customer : khách hàng x quý (by=quarter) hoặc x năm (by=year)
  @GetMapping("/table/{type}")
  public ResponseEntity<InvoiceStatisticsService.PivotTable> table(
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
    return ResponseEntity.ok(
        invoiceStatisticsService.getTable(
            type, year, by, fromYear, toYear, fromDate, toDate, measure, rank, top));
  }
}
