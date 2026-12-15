package com.bookstore.backend.controller;

import com.bookstore.backend.dto.OrderDTO;
import com.bookstore.backend.dto.search.AdvancedSearchRequest;
import com.bookstore.backend.dto.search.SearchResponse;
import com.bookstore.backend.service.OrderService;
import com.bookstore.backend.service.StatisticsService;
import com.bookstore.backend.utils.CurrentUserResolver;
import java.time.LocalDate;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import org.springframework.data.domain.Page;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/order")
@CrossOrigin(origins = "*")
public class OrderController {

  private final OrderService orderService;
  private final StatisticsService statisticsService;
  private final CurrentUserResolver currentUserResolver;

  public OrderController(
      OrderService orderService,
      StatisticsService statisticsService,
      CurrentUserResolver currentUserResolver) {
    this.orderService = orderService;
    this.statisticsService = statisticsService;
    this.currentUserResolver = currentUserResolver;
  }

  // order cho admin
  @GetMapping
  public ResponseEntity<?> getAllOrders(
      @RequestParam(defaultValue = "1") int page,
      @RequestParam(defaultValue = "12") int limit,
      @RequestParam(required = false) String q,
      @RequestParam(required = false) Integer status,
      @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE)
          LocalDate start,
      @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE)
          LocalDate end) {
    Page<OrderDTO> orderPage = orderService.getAllOrders(page, limit, q, status, start, end);

    List<Integer> statuses = Arrays.asList(0, 3, 4, 5, 6);
    Map<Integer, Long> totalByStatus = orderService.getOrderCountByStatus(statuses);

    return ResponseEntity.ok(
        Map.of(
            "orders", orderPage.getContent(),
            "totalPages", orderPage.getTotalPages(),
            "total", orderPage.getTotalElements(),
            "totalByStatus", totalByStatus));
  }

  // tìm kiếm nâng cao trên danh sách RAM: nhóm điều kiện AND/OR với >, <, =, >=, <=
  @PostMapping("/search")
  public ResponseEntity<SearchResponse<OrderDTO>> searchOrders(
      @RequestBody(required = false) AdvancedSearchRequest request) {
    return ResponseEntity.ok(orderService.searchOrders(request));
  }

  @GetMapping("/search-options")
  public ResponseEntity<Map<String, Object>> getSearchOptions() {
    return ResponseEntity.ok(orderService.getSearchOptions());
  }

  @GetMapping("/status-count")
  public ResponseEntity<Map<Integer, Long>> getStatusCount() {
    return ResponseEntity.ok(
        orderService.getOrderCountByStatus(Arrays.asList(-1, 0, 1, 2, 3, 4, 5, 6)));
  }

  @GetMapping("/{id}")
  public ResponseEntity<OrderDTO> getOrderById(@PathVariable String id) {
    OrderDTO orderDTO = orderService.getOrderById(id);
    return ResponseEntity.ok(orderDTO);
  }

  // Nhân viên: xác nhận đơn (status=1) hoặc hủy đơn (status=4, kèm lý do) khi chưa giao cho ĐVVC
  @PutMapping("/{id}")
  public ResponseEntity<OrderDTO> updateOrderStatus(
      @PathVariable("id") String orderId,
      @RequestParam Integer status,
      @RequestParam(required = false) String reason,
      @RequestHeader(value = "Authorization", required = false) String authHeader) {
    String staffId = currentUserResolver.resolveUserId(authHeader);
    OrderDTO updatedOrder =
        reason == null
            ? orderService.updateOrderStatus(orderId, status, staffId)
            : orderService.updateOrderStatus(orderId, status, staffId, reason);
    return ResponseEntity.ok(updatedOrder);
  }

  // Nhân viên duyệt / từ chối yêu cầu trả hàng của khách
  @PostMapping("/{id}/return/approve")
  public ResponseEntity<OrderDTO> approveReturn(
      @PathVariable("id") String orderId,
      @RequestHeader(value = "Authorization", required = false) String authHeader) {
    return ResponseEntity.ok(
        orderService.approveReturn(orderId, currentUserResolver.resolveUserId(authHeader)));
  }

  @PostMapping("/{id}/return/reject")
  public ResponseEntity<OrderDTO> rejectReturn(
      @PathVariable("id") String orderId,
      @RequestBody(required = false) Map<String, String> body,
      @RequestHeader(value = "Authorization", required = false) String authHeader) {
    return ResponseEntity.ok(
        orderService.rejectReturn(
            orderId,
            currentUserResolver.resolveUserId(authHeader),
            body == null ? null : body.get("reason")));
  }

  // order cho customer
  @PostMapping("/user/{userId}")
  public ResponseEntity<OrderDTO> createOrder(
      @RequestBody OrderDTO orderDTO, @PathVariable String userId) {
    OrderDTO createdOrder = orderService.createOrder(orderDTO, userId);
    return ResponseEntity.ok(createdOrder);
  }

  // Khách tự hủy đơn (khi đơn còn chờ thanh toán / chờ xác nhận) - chỉ chủ đơn được hủy
  @PostMapping("/user/{userId}/{orderCode}/cancel")
  public ResponseEntity<?> cancelByCustomer(
      @PathVariable String userId,
      @PathVariable String orderCode,
      @RequestBody(required = false) Map<String, String> body,
      @RequestHeader(value = "Authorization", required = false) String authHeader) {
    if (!userId.equals(currentUserResolver.resolveUserId(authHeader))) {
      return forbidden();
    }
    return ResponseEntity.ok(
        orderService.cancelByCustomer(userId, orderCode, body == null ? null : body.get("reason")));
  }

  // Khách yêu cầu trả hàng (trong thời hạn sau khi nhận hàng) - cửa hàng duyệt
  @PostMapping("/user/{userId}/{orderCode}/return")
  public ResponseEntity<?> requestReturn(
      @PathVariable String userId,
      @PathVariable String orderCode,
      @RequestBody(required = false) Map<String, String> body,
      @RequestHeader(value = "Authorization", required = false) String authHeader) {
    if (!userId.equals(currentUserResolver.resolveUserId(authHeader))) {
      return forbidden();
    }
    return ResponseEntity.ok(
        orderService.requestReturn(userId, orderCode, body == null ? null : body.get("reason")));
  }

  private static ResponseEntity<Map<String, Object>> forbidden() {
    return ResponseEntity.status(403)
        .body(
            Map.of(
                "status",
                403,
                "error",
                "Forbidden",
                "message",
                "Bạn cần đăng nhập đúng tài khoản đặt đơn hàng này"));
  }

  @GetMapping("/user/{userId}/{orderCode}")
  public ResponseEntity<OrderDTO> getOrderByUserAndCode(
      @PathVariable String userId, @PathVariable String orderCode) {
    OrderDTO order = orderService.getOrderByUserAndCode(userId, orderCode);
    return ResponseEntity.ok(order);
  }

  @GetMapping("/user/{userId}")
  public ResponseEntity<?> getOrdersByUser(
      @PathVariable String userId,
      @RequestParam(defaultValue = "1") int page,
      @RequestParam(defaultValue = "12") int limit,
      @RequestParam(required = false) Integer status) {
    Page<OrderDTO> orderPage = orderService.getOrdersByUserAndStatus(userId, page, limit, status);

    return ResponseEntity.ok(
        Map.of(
            "orders", orderPage.getContent(),
            "totalPages", orderPage.getTotalPages(),
            "total", orderPage.getTotalElements()));
  }

  @GetMapping("/statistics")
  public ResponseEntity<Map<String, Object>> getOrderStats() {
    return ResponseEntity.ok(statisticsService.getOverview());
  }
}
