package com.bookstore.backend.controller;

import com.bookstore.backend.service.ExcelImportService;
import java.util.Map;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.CrossOrigin;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;

/** Đọc file Excel (.xls / .xlsx) do người dùng tải lên. */
@RestController
@RequestMapping("/api")
@CrossOrigin(origins = "*")
public class ExcelImportController {

  private final ExcelImportService excelImportService;

  public ExcelImportController(ExcelImportService excelImportService) {
    this.excelImportService = excelImportService;
  }

  // đọc các dòng phiếu nhập -> trả về để điền sẵn form "Lập phiếu nhập" (chưa lưu)
  @PostMapping(
      value = "/import-receipt/parse-excel",
      consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
  public ResponseEntity<Map<String, Object>> parseImportReceipt(
      @RequestParam("file") MultipartFile file) {
    return ResponseEntity.ok(excelImportService.parseImportReceipt(file));
  }

  // thêm hàng loạt sách từ file Excel
  @PostMapping(value = "/book/import-excel", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
  public ResponseEntity<Map<String, Object>> importBooks(@RequestParam("file") MultipartFile file) {
    return ResponseEntity.ok(excelImportService.importBooks(file));
  }
}
