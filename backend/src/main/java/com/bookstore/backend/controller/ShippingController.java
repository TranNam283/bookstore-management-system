package com.bookstore.backend.controller;

import com.bookstore.backend.dto.OrderDTO;
import com.bookstore.backend.dto.ShippingWebhookRequest;
import com.bookstore.backend.service.ShippingService;
import com.bookstore.backend.utils.CurrentUserResolver;
import java.util.Map;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

/** Vận chuyển: cửa hàng tạo vận đơn, đơn vị vận chuyển báo trạng thái về (webhook). */
@RestController
@RequestMapping("/api/shipping")
@CrossOrigin(origins = "*")
public class ShippingController {

  private final ShippingService shippingService;
  private final CurrentUserResolver currentUserResolver;

  public ShippingController(
      ShippingService shippingService, CurrentUserResolver currentUserResolver) {
    this.shippingService = shippingService;
    this.currentUserResolver = currentUserResolver;
  }

  // Nhân viên bàn giao đơn đã xác nhận cho đơn vị vận chuyển (tạo vận đơn)
  @PostMapping("/orders/{orderId}")
  public ResponseEntity<OrderDTO> createShipment(
      @PathVariable String orderId,
      @RequestHeader(value = "Authorization", required = false) String authHeader) {
    String staffId = currentUserResolver.resolveUserId(authHeader);
    return ResponseEntity.ok(shippingService.createShipment(orderId, staffId));
  }

  // Đơn vị vận chuyển gọi về khi trạng thái vận đơn thay đổi (có chữ ký HMAC)
  @PostMapping("/webhook")
  public ResponseEntity<Map<String, Object>> webhook(@RequestBody ShippingWebhookRequest request) {
    shippingService.handleWebhook(request);
    return ResponseEntity.ok(Map.of("success", true));
  }
}
