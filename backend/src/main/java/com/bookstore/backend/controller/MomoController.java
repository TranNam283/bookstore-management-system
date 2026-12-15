package com.bookstore.backend.controller;

import com.bookstore.backend.dto.MomoResponse;
import com.bookstore.backend.dto.OrderDTO;
import com.bookstore.backend.service.MomoService;
import com.bookstore.backend.service.OrderService;
import com.bookstore.backend.service.OrderService.PaymentResult;
import com.bookstore.backend.utils.OrderStatus;
import jakarta.persistence.EntityNotFoundException;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Objects;
import lombok.RequiredArgsConstructor;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

/**
 * Thanh toán MoMo:
 *
 * <ol>
 *   <li>Khách đặt hàng (đơn "Chờ thanh toán") -> {@code POST /qr/{orderCode}} lấy payUrl rồi chuyển
 *       sang trang thanh toán.
 *   <li>Thanh toán xong, MoMo báo kết quả bằng 2 đường: gọi thẳng server ({@code POST /ipn}) và
 *       chuyển trình duyệt của khách về ({@code GET /redirect}). Cả hai đều kiểm tra chữ ký rồi đi
 *       qua cùng một hàm {@link OrderService#handleMomoResult}.
 * </ol>
 *
 * Chế độ giả lập ({@code momo.mode=simulator}): trang {@code /payment/momo-simulator} của frontend
 * đóng vai MoMo, gọi {@code POST /simulator/{orderCode}}.
 */
@RestController
@RequestMapping("/api/payment/momo")
@RequiredArgsConstructor
@CrossOrigin(origins = "*")
public class MomoController {

  @Value("${frontend.url}")
  private String frontendUrl;

  private final MomoService momoService;
  private final OrderService orderService;

  // Khách bấm thanh toán (lần đầu hoặc thanh toán lại): tạo yêu cầu thanh toán -> payUrl
  @PostMapping("/qr/{orderCode}")
  public ResponseEntity<MomoResponse> payWithMomo(@PathVariable String orderCode) {
    OrderDTO order = orderService.getOrderByOrderCode(orderCode);
    requireAwaitingPayment(order);
    return ResponseEntity.ok(momoService.createPayment(order));
  }

  // MoMo chuyển trình duyệt của khách về đây (kết quả nằm trên query string, có chữ ký)
  @GetMapping("/redirect")
  public ResponseEntity<Void> handleRedirect(@RequestParam Map<String, String> params) {
    String target;
    try {
      target = frontendUrl + resultPath(orderService.handleMomoResult(params));
    } catch (IllegalArgumentException | EntityNotFoundException e) {
      target = frontendUrl + "/order-result?result=invalid";
    }
    return ResponseEntity.status(302).header("Location", target).build();
  }

  // MoMo gọi thẳng server báo kết quả (IPN) - vẫn cập nhật đơn khi khách đã đóng trình duyệt
  @PostMapping("/ipn")
  public ResponseEntity<Void> ipn(@RequestBody Map<String, Object> body) {
    Map<String, String> params = new HashMap<>();
    body.forEach((k, v) -> params.put(k, v == null ? "" : String.valueOf(v)));
    orderService.handleMomoResult(params);
    return ResponseEntity.noContent().build();
  }

  // ---------------------------------------------------- cổng thanh toán giả lập (chạy local)

  @GetMapping("/simulator/{orderCode}")
  public ResponseEntity<Map<String, Object>> simulatorInfo(@PathVariable String orderCode) {
    requireSimulator();
    OrderDTO order = orderService.getOrderByOrderCode(orderCode);
    Map<String, Object> info = new LinkedHashMap<>();
    info.put("orderCode", order.getOrderCode());
    info.put("amount", Math.round(order.getTotal() == null ? 0 : order.getTotal()));
    info.put("status", order.getStatus());
    info.put("expiresAt", order.getPaymentExpiresAt());
    info.put("receiver", order.getFullname());
    info.put("totalQuantity", order.getTotalQuantity());
    return ResponseEntity.ok(info);
  }

  /**
   * Trang giả lập đóng vai MoMo: khách bấm "Thanh toán" hoặc "Hủy giao dịch" -> tạo kết quả có chữ
   * ký như MoMo gửi về -> xử lý như MoMo thật -> trả về trang kết quả để chuyển khách tới.
   */
  @PostMapping("/simulator/{orderCode}")
  public ResponseEntity<Map<String, String>> simulate(
      @PathVariable String orderCode, @RequestBody Map<String, String> body) {
    requireSimulator();
    boolean success = "success".equalsIgnoreCase(body.get("result"));
    OrderDTO order = orderService.getOrderByOrderCode(orderCode);
    if (success) {
      requireAwaitingPayment(order);
    }
    Map<String, String> momoResult =
        momoService.simulateResult(
            orderCode, Math.round(order.getTotal() == null ? 0 : order.getTotal()), success);
    PaymentResult result = orderService.handleMomoResult(momoResult);
    return ResponseEntity.ok(
        Map.of("outcome", result.outcome().name(), "redirectUrl", resultPath(result)));
  }

  private void requireSimulator() {
    if (!momoService.isSimulator()) {
      throw new IllegalStateException(
          "Cổng thanh toán giả lập chỉ dùng khi chạy với momo.mode=simulator");
    }
  }

  private void requireAwaitingPayment(OrderDTO order) {
    if (!Objects.equals(order.getStatus(), OrderStatus.AWAITING_PAYMENT)) {
      throw new IllegalStateException(
          "Đơn hàng đang \"" + OrderStatus.name(order.getStatus()) + "\", không cần thanh toán");
    }
    if (orderService.isPaymentExpired(order)) {
      throw new IllegalStateException("Đơn hàng đã quá hạn thanh toán, vui lòng đặt lại");
    }
  }

  /** Trang kết quả trên frontend ứng với kết quả thanh toán. */
  private static String resultPath(PaymentResult result) {
    String code = "&orderCode=" + result.orderCode();
    return switch (result.outcome()) {
      case PAID -> "/order-result?result=successful" + code;
      case FAILED -> "/order-result?result=payment-failed" + code;
      case OUT_OF_STOCK -> "/order-result?result=fail" + code;
      case LATE_REFUNDED -> "/order-result?result=late-refunded" + code;
    };
  }
}
