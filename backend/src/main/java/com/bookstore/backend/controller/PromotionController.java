package com.bookstore.backend.controller;

import com.bookstore.backend.dto.PromotionDTO;
import com.bookstore.backend.service.PromotionService;
import com.bookstore.backend.utils.CurrentUserResolver;
import java.util.List;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.CrossOrigin;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * Quy tắc giảm giá của chương trình khuyến mãi (giảm theo sản phẩm / theo hóa đơn) + danh sách quy
 * tắc đang chạy (trang khách hàng).
 */
@RestController
@RequestMapping("/api/promotion")
@CrossOrigin(origins = "*")
public class PromotionController {

  private final PromotionService promotionService;
  private final CurrentUserResolver currentUserResolver;

  public PromotionController(
      PromotionService promotionService, CurrentUserResolver currentUserResolver) {
    this.promotionService = promotionService;
    this.currentUserResolver = currentUserResolver;
  }

  // các quy tắc của chương trình đang chạy (công khai)
  @GetMapping("/active")
  public ResponseEntity<List<PromotionDTO>> active() {
    return ResponseEntity.ok(promotionService.getRunning());
  }

  // thêm quy tắc vào chương trình (dto.programId)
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

  @DeleteMapping("/{id}")
  public ResponseEntity<Void> delete(@PathVariable String id) {
    promotionService.delete(id);
    return ResponseEntity.noContent().build();
  }
}
