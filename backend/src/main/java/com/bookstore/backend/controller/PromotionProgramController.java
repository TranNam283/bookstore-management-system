package com.bookstore.backend.controller;

import com.bookstore.backend.dto.BookDTO;
import com.bookstore.backend.dto.PromotionDTO;
import com.bookstore.backend.dto.PromotionProgramDTO;
import com.bookstore.backend.dto.search.AdvancedSearchRequest;
import com.bookstore.backend.dto.search.SearchResponse;
import com.bookstore.backend.service.BookService;
import com.bookstore.backend.service.PromotionProgramService;
import com.bookstore.backend.service.PromotionService;
import com.bookstore.backend.service.StatisticsService;
import com.bookstore.backend.service.VoucherService;
import com.bookstore.backend.utils.CurrentUserResolver;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.CrossOrigin;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * Chương trình khuyến mãi (quản trị): mỗi chương trình gồm giảm theo sản phẩm, giảm theo hóa đơn và
 * voucher. Thêm / sửa từng phần ở {@code /api/promotion} (quy tắc giảm) và {@code /api/voucher}.
 */
@RestController
@RequestMapping("/api/promotion-program")
@CrossOrigin(origins = "*")
public class PromotionProgramController {

  private final PromotionProgramService programService;
  private final PromotionService promotionService;
  private final VoucherService voucherService;
  private final StatisticsService statisticsService;
  private final BookService bookService;
  private final CurrentUserResolver currentUserResolver;

  public PromotionProgramController(
      PromotionProgramService programService,
      PromotionService promotionService,
      VoucherService voucherService,
      StatisticsService statisticsService,
      BookService bookService,
      CurrentUserResolver currentUserResolver) {
    this.programService = programService;
    this.promotionService = promotionService;
    this.voucherService = voucherService;
    this.statisticsService = statisticsService;
    this.bookService = bookService;
    this.currentUserResolver = currentUserResolver;
  }

  private Map<String, PromotionProgramDTO> effects() {
    return statisticsService.getProgramEffects(
        programService.programOfRules(), programService.programOfVouchers());
  }

  // tìm kiếm nâng cao trên danh sách RAM, kèm hiệu quả bán hàng của từng chương trình
  @PostMapping("/search")
  public ResponseEntity<SearchResponse<PromotionProgramDTO>> search(
      @RequestBody(required = false) AdvancedSearchRequest request) {
    return ResponseEntity.ok(programService.search(request, effects()));
  }

  // chi tiết: thông tin, 3 phần của chương trình, sách đang được giảm, hóa đơn đã áp dụng
  @GetMapping("/{id}")
  public ResponseEntity<Map<String, Object>> detail(@PathVariable String id) {
    PromotionProgramDTO program =
        PromotionProgramService.withEffect(programService.getById(id), effects());
    List<PromotionDTO> rules = promotionService.getByProgram(id);
    List<PromotionDTO> productRules =
        rules.stream().filter(r -> !PromotionService.isOrderScope(r)).toList();

    // sách được giảm theo sản phẩm: mức giảm lớn nhất trong các quy tắc của chương trình
    List<Map<String, Object>> books = new ArrayList<>();
    for (BookDTO b : bookService.getCachedBooks()) {
      String categoryId = b.getCategory() != null ? b.getCategory().getId() : null;
      double promo = -1;
      for (PromotionDTO rule : productRules) {
        if (PromotionService.appliesTo(rule, b.getId(), categoryId)) {
          promo = Math.max(promo, PromotionService.unitDiscount(rule, b.getPrice()));
        }
      }
      if (promo < 0) {
        continue;
      }
      double best = Math.max(promo, Math.min(b.getDiscount(), b.getPrice()));
      Map<String, Object> row = new LinkedHashMap<>();
      row.put("id", b.getId());
      row.put("title", b.getTitle());
      row.put("category", b.getCategory() != null ? b.getCategory().getName().trim() : null);
      row.put("price", b.getPrice());
      row.put("ownDiscount", b.getDiscount());
      row.put("promotionDiscount", promo);
      row.put("finalPrice", b.getPrice() - best);
      row.put("promotionWins", promo > b.getDiscount());
      books.add(row);
    }

    Map<String, Object> result = new LinkedHashMap<>();
    result.put("program", program);
    result.put("productRules", productRules);
    result.put("orderRules", rules.stream().filter(PromotionService::isOrderScope).toList());
    result.put("vouchers", voucherService.getByProgram(id));
    result.put("books", books);
    result.put(
        "orders",
        statisticsService.getProgramOrders(
            id, programService.programOfRules(), programService.programOfVouchers()));
    return ResponseEntity.ok(result);
  }

  @PostMapping
  public ResponseEntity<PromotionProgramDTO> create(
      @RequestBody PromotionProgramDTO dto,
      @RequestHeader(value = "Authorization", required = false) String authHeader) {
    return ResponseEntity.ok(
        programService.create(dto, currentUserResolver.resolveUserId(authHeader)));
  }

  @PutMapping("/{id}")
  public ResponseEntity<PromotionProgramDTO> update(
      @PathVariable String id, @RequestBody PromotionProgramDTO dto) {
    return ResponseEntity.ok(programService.update(id, dto));
  }

  @PatchMapping("/{id}/status")
  public ResponseEntity<PromotionProgramDTO> updateStatus(
      @PathVariable String id, @RequestBody Map<String, Integer> body) {
    return ResponseEntity.ok(programService.updateStatus(id, body.get("status")));
  }

  @DeleteMapping("/{id}")
  public ResponseEntity<Void> delete(@PathVariable String id) {
    programService.delete(id);
    return ResponseEntity.noContent().build();
  }
}
