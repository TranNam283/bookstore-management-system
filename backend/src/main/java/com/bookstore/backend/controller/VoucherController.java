package com.bookstore.backend.controller;

import com.bookstore.backend.dto.OrderDetailDTO;
import com.bookstore.backend.dto.VoucherDTO;
import com.bookstore.backend.dto.search.AdvancedSearchRequest;
import com.bookstore.backend.dto.search.SearchResponse;
import com.bookstore.backend.service.OrderService;
import com.bookstore.backend.service.VoucherService;
import com.bookstore.backend.utils.CurrentUserResolver;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import lombok.Data;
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
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/** Voucher: quản trị mã giảm giá + khách áp mã ở trang thanh toán. */
@RestController
@RequestMapping("/api/voucher")
@CrossOrigin(origins = "*")
public class VoucherController {

  /** Yêu cầu áp mã: mã + các dòng hàng trong giỏ (server tự tính giá, không tin giá client). */
  @Data
  public static class ApplyRequest {
    private String code;
    private String userId;
    private List<OrderDetailDTO> items;
  }

  private final VoucherService voucherService;
  private final OrderService orderService;
  private final CurrentUserResolver currentUserResolver;

  public VoucherController(
      VoucherService voucherService,
      OrderService orderService,
      CurrentUserResolver currentUserResolver) {
    this.voucherService = voucherService;
    this.orderService = orderService;
    this.currentUserResolver = currentUserResolver;
  }

  @PostMapping("/search")
  public ResponseEntity<SearchResponse<VoucherDTO>> search(
      @RequestBody(required = false) AdvancedSearchRequest request) {
    return ResponseEntity.ok(voucherService.search(request));
  }

  // mã khách đang dùng được (trang thanh toán)
  @GetMapping("/available")
  public ResponseEntity<List<VoucherDTO>> available(
      @RequestParam(required = false) String userId,
      @RequestHeader(value = "Authorization", required = false) String authHeader) {
    String uid = userId != null ? userId : currentUserResolver.resolveUserId(authHeader);
    return ResponseEntity.ok(voucherService.getAvailable(uid));
  }

  // khách áp mã: trả về báo giá (giảm khuyến mãi từng dòng, giảm voucher, tổng thanh toán)
  @PostMapping("/apply")
  public ResponseEntity<Map<String, Object>> apply(
      @RequestBody ApplyRequest request,
      @RequestHeader(value = "Authorization", required = false) String authHeader) {
    String uid =
        request.getUserId() != null
            ? request.getUserId()
            : currentUserResolver.resolveUserId(authHeader);
    return ResponseEntity.ok(orderService.quote(request.getItems(), request.getCode(), uid));
  }

  // chi tiết voucher + lịch sử dùng mã
  @GetMapping("/{id}")
  public ResponseEntity<Map<String, Object>> detail(@PathVariable String id) {
    Map<String, Object> result = new LinkedHashMap<>();
    result.put("voucher", voucherService.getById(id));
    result.put("usages", voucherService.getUsages(id));
    return ResponseEntity.ok(result);
  }

  @PostMapping
  public ResponseEntity<VoucherDTO> create(
      @RequestBody VoucherDTO dto,
      @RequestHeader(value = "Authorization", required = false) String authHeader) {
    return ResponseEntity.ok(
        voucherService.create(dto, currentUserResolver.resolveUserId(authHeader)));
  }

  @PutMapping("/{id}")
  public ResponseEntity<VoucherDTO> update(@PathVariable String id, @RequestBody VoucherDTO dto) {
    return ResponseEntity.ok(voucherService.update(id, dto));
  }

  @PatchMapping("/{id}/status")
  public ResponseEntity<VoucherDTO> updateStatus(
      @PathVariable String id, @RequestBody Map<String, Integer> body) {
    return ResponseEntity.ok(voucherService.updateStatus(id, body.get("status")));
  }

  @DeleteMapping("/{id}")
  public ResponseEntity<Void> delete(@PathVariable String id) {
    voucherService.delete(id);
    return ResponseEntity.noContent().build();
  }
}
