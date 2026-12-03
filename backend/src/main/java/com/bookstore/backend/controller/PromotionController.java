package com.bookstore.backend.controller;

import com.bookstore.backend.dto.BookDTO;
import com.bookstore.backend.dto.PromotionDTO;
import com.bookstore.backend.dto.search.AdvancedSearchRequest;
import com.bookstore.backend.dto.search.SearchResponse;
import com.bookstore.backend.service.BookService;
import com.bookstore.backend.service.PromotionService;
import com.bookstore.backend.service.StatisticsService;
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

/** Chương trình khuyến mãi (quản trị) + danh sách chương trình đang chạy (trang khách hàng). */
@RestController
@RequestMapping("/api/promotion")
@CrossOrigin(origins = "*")
public class PromotionController {

  private final PromotionService promotionService;
  private final StatisticsService statisticsService;
  private final BookService bookService;
  private final CurrentUserResolver currentUserResolver;

  public PromotionController(
      PromotionService promotionService,
      StatisticsService statisticsService,
      BookService bookService,
      CurrentUserResolver currentUserResolver) {
    this.promotionService = promotionService;
    this.statisticsService = statisticsService;
    this.bookService = bookService;
    this.currentUserResolver = currentUserResolver;
  }

  // tìm kiếm nâng cao trên danh sách RAM, kèm hiệu quả bán hàng của từng chương trình
  @PostMapping("/search")
  public ResponseEntity<SearchResponse<PromotionDTO>> search(
      @RequestBody(required = false) AdvancedSearchRequest request) {
    return ResponseEntity.ok(
        promotionService.search(request, statisticsService.getPromotionEffects()));
  }

  // các chương trình đang chạy (công khai)
  @GetMapping("/active")
  public ResponseEntity<List<PromotionDTO>> active() {
    return ResponseEntity.ok(promotionService.getRunning());
  }

  // chi tiết: thông tin, sách được áp dụng (giá trước / sau khuyến mãi), hóa đơn đã áp dụng
  @GetMapping("/{id}")
  public ResponseEntity<Map<String, Object>> detail(@PathVariable String id) {
    PromotionDTO promotion =
        PromotionService.withEffect(
            promotionService.getById(id), statisticsService.getPromotionEffects());

    List<Map<String, Object>> books = new ArrayList<>();
    for (BookDTO b : bookService.getCachedBooks()) {
      String categoryId = b.getCategory() != null ? b.getCategory().getId() : null;
      if (!PromotionService.appliesTo(promotion, b.getId(), categoryId)) {
        continue;
      }
      double promo = PromotionService.unitDiscount(promotion, b.getPrice());
      double best = Math.max(promo, Math.min(b.getDiscount(), b.getPrice()));
      Map<String, Object> row = new LinkedHashMap<>();
      row.put("id", b.getId());
      row.put("title", b.getTitle());
      row.put(
          "image", b.getImages() == null || b.getImages().isEmpty() ? null : b.getImages().get(0));
      row.put("category", b.getCategory() != null ? b.getCategory().getName().trim() : null);
      row.put("price", b.getPrice());
      row.put("ownDiscount", b.getDiscount());
      row.put("promotionDiscount", promo);
      row.put("finalPrice", b.getPrice() - best);
      row.put("promotionWins", promo > b.getDiscount());
      row.put("stock", b.getStock());
      books.add(row);
    }

    Map<String, Object> result = new LinkedHashMap<>();
    result.put("promotion", promotion);
    result.put("books", books);
    result.put("orders", statisticsService.getPromotionOrders(id));
    return ResponseEntity.ok(result);
  }

  @PostMapping
  public ResponseEntity<PromotionDTO> create(
      @RequestBody PromotionDTO dto,
      @RequestHeader(value = "Authorization", required = false) String authHeader) {
    return ResponseEntity.ok(
        promotionService.create(dto, currentUserResolver.resolveUserId(authHeader)));
  }

  @PutMapping("/{id}")
  public ResponseEntity<PromotionDTO> update(
      @PathVariable String id, @RequestBody PromotionDTO dto) {
    return ResponseEntity.ok(promotionService.update(id, dto));
  }

  @PatchMapping("/{id}/status")
  public ResponseEntity<PromotionDTO> updateStatus(
      @PathVariable String id, @RequestBody Map<String, Integer> body) {
    return ResponseEntity.ok(promotionService.updateStatus(id, body.get("status")));
  }

  @DeleteMapping("/{id}")
  public ResponseEntity<Void> delete(@PathVariable String id) {
    promotionService.delete(id);
    return ResponseEntity.noContent().build();
  }
}
