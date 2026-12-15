package com.bookstore.backend.service;

import com.bookstore.backend.cache.CacheNames;
import com.bookstore.backend.cache.DataCacheRegistry;
import com.bookstore.backend.dto.OrderDTO;
import com.bookstore.backend.dto.ShippingWebhookRequest;
import com.bookstore.backend.entities.Order;
import com.bookstore.backend.entities.Shipment;
import com.bookstore.backend.entities.User;
import com.bookstore.backend.repository.OrderRepository;
import com.bookstore.backend.repository.ShipmentRepository;
import com.bookstore.backend.repository.UserRepository;
import com.bookstore.backend.utils.HmacUtils;
import com.bookstore.backend.utils.OrderStatus;
import jakarta.persistence.EntityNotFoundException;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.time.format.DateTimeParseException;
import java.util.Locale;
import java.util.Objects;
import java.util.concurrent.ThreadLocalRandom;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Giao hàng qua đơn vị vận chuyển (ĐVVC - bên thứ 3), giống cách các shop làm với GHN / GHTK:
 *
 * <ol>
 *   <li>Nhân viên xác nhận đơn, đóng gói rồi <b>tạo vận đơn</b>: gửi đơn sang ĐVVC, nhận mã vận
 *       đơn.
 *   <li>ĐVVC đến lấy hàng, giao hàng, và <b>tự báo trạng thái về</b> cho cửa hàng qua webhook (có
 *       chữ ký HMAC). Cửa hàng không tự chuyển "Đang giao" / "Giao thành công".
 * </ol>
 */
@Service
public class ShippingService {

  public static final String CARRIER_NAME = "Đơn vị vận chuyển (giả lập)";
  private static final String WAREHOUSE = "Kho cửa hàng";

  @Value("${app.shipping.webhook-secret:bookstore-shipping-webhook-secret}")
  private String webhookSecret = "bookstore-shipping-webhook-secret";

  private final OrderRepository orderRepository;
  private final ShipmentRepository shipmentRepository;
  private final UserRepository userRepository;
  private final OrderService orderService;
  private final DataCacheRegistry cacheRegistry;

  public ShippingService(
      OrderRepository orderRepository,
      ShipmentRepository shipmentRepository,
      UserRepository userRepository,
      OrderService orderService,
      DataCacheRegistry cacheRegistry) {
    this.orderRepository = orderRepository;
    this.shipmentRepository = shipmentRepository;
    this.userRepository = userRepository;
    this.orderService = orderService;
    this.cacheRegistry = cacheRegistry;
  }

  // ===================================================== cửa hàng -> ĐVVC

  /**
   * Nhân viên bàn giao đơn đã xác nhận cho ĐVVC: tạo vận đơn, nhận mã vận đơn. Đơn vẫn "Đã xác
   * nhận" (chờ lấy hàng) cho tới khi ĐVVC báo đã lấy hàng.
   */
  @Transactional
  public OrderDTO createShipment(String orderId, String staffId) {
    Order order =
        orderRepository
            .findById(orderId)
            .orElseThrow(() -> new EntityNotFoundException("Đơn hàng không tìm thấy"));
    if (!Objects.equals(order.getStatus(), OrderStatus.CONFIRMED)) {
      throw new IllegalStateException(
          "Chỉ tạo vận đơn cho đơn \"Đã xác nhận\" (đơn đang \""
              + OrderStatus.name(order.getStatus())
              + "\")");
    }
    if (order.getShipment() != null) {
      throw new IllegalStateException("Đơn đã có vận đơn " + order.getShipment().getTrackingCode());
    }
    User staff =
        staffId == null
            ? null
            : userRepository
                .findById(staffId)
                .filter(u -> u.getRole() != null && u.getRole() >= 0 && u.getRole() <= 2)
                .orElse(null);

    // "gọi API tạo đơn" của ĐVVC -> nhận mã vận đơn
    String trackingCode = newTrackingCode();
    Shipment shipment =
        Shipment.builder()
            .order(order)
            .carrier(CARRIER_NAME)
            .trackingCode(trackingCode)
            .status(Shipment.READY_TO_PICK)
            .codAmount("cod".equalsIgnoreCase(order.getPaymethod()) ? order.getTotal() : 0.0)
            .createdBy(staff)
            .createdAt(LocalDateTime.now())
            .build();
    shipment.addEvent(
        Shipment.READY_TO_PICK,
        "Cửa hàng đã tạo vận đơn, chờ đơn vị vận chuyển đến lấy hàng",
        WAREHOUSE,
        LocalDateTime.now());
    shipmentRepository.save(shipment);
    order.setShipment(shipment);
    order.addHistory(
        order.getStatus(),
        order.getStatus(),
        staff,
        "Tạo vận đơn " + trackingCode + " - bàn giao cho " + CARRIER_NAME,
        OrderStatus.Actor.STAFF.name());
    Order saved = orderRepository.save(order);
    cacheRegistry.invalidate(CacheNames.ORDERS);
    return orderService.toDTO(saved);
  }

  private String newTrackingCode() {
    String code;
    do {
      code =
          "VC"
              + LocalDate.now().format(DateTimeFormatter.ofPattern("yyMMdd"))
              + ThreadLocalRandom.current().nextInt(100_000, 1_000_000);
    } while (shipmentRepository.existsByTrackingCode(code));
    return code;
  }

  // ===================================================== ĐVVC -> cửa hàng (webhook)

  /** Chuỗi được ký: các khóa xếp theo a-z (cùng quy ước với MoMo). */
  static String rawSignature(ShippingWebhookRequest r) {
    return "location="
        + nz(r.getLocation())
        + "&note="
        + nz(r.getNote())
        + "&status="
        + nz(r.getStatus())
        + "&time="
        + nz(r.getTime())
        + "&trackingCode="
        + nz(r.getTrackingCode());
  }

  /** ĐVVC ký dữ liệu bằng khóa bí mật chung (trang giả lập ĐVVC dùng hàm này). */
  public ShippingWebhookRequest sign(ShippingWebhookRequest request) {
    return request.toBuilder()
        .signature(HmacUtils.hmacSha256Hex(rawSignature(request), webhookSecret))
        .build();
  }

  public boolean verify(ShippingWebhookRequest request) {
    return HmacUtils.matches(
        HmacUtils.hmacSha256Hex(rawSignature(request), webhookSecret), request.getSignature());
  }

  /**
   * ĐVVC báo trạng thái vận đơn. Kiểm tra chữ ký (ai không có khóa bí mật thì không giả mạo được
   * "giao thành công"), cập nhật hành trình vận đơn và chuyển trạng thái hóa đơn tương ứng:
   * PICKED_UP -> Đang giao, DELIVERED -> Giao thành công, FAILED -> Giao thất bại.
   */
  @Transactional
  public void handleWebhook(ShippingWebhookRequest request) {
    if (request == null || !verify(request)) {
      throw new IllegalArgumentException("Chữ ký webhook của đơn vị vận chuyển không hợp lệ");
    }
    Shipment shipment =
        shipmentRepository
            .findByTrackingCode(request.getTrackingCode())
            .orElseThrow(() -> new EntityNotFoundException("Không tìm thấy vận đơn"));
    String next = request.getStatus();
    if (!Shipment.LABELS.containsKey(next) || Shipment.CANCELLED.equals(next)) {
      throw new IllegalArgumentException("Trạng thái vận đơn không hợp lệ: " + next);
    }
    // ĐVVC gửi lại cùng một trạng thái (gửi lại webhook) -> bỏ qua
    if (next.equals(shipment.getStatus()) && !Shipment.DELIVERING.equals(next)) {
      return;
    }
    if (!shipment.canMoveTo(next)) {
      throw new IllegalStateException(
          "Vận đơn đang \""
              + Shipment.LABELS.get(shipment.getStatus())
              + "\", không thể chuyển sang \""
              + Shipment.LABELS.get(next)
              + "\"");
    }

    LocalDateTime time = parseTime(request.getTime());
    String note =
        request.getNote() == null || request.getNote().isBlank() ? null : request.getNote();
    shipment.setStatus(next);
    shipment.addEvent(next, describe(next, note), request.getLocation(), time);

    Order order = shipment.getOrder();
    String tracking = " (vận đơn " + shipment.getTrackingCode() + ")";
    switch (next) {
      case Shipment.PICKED_UP -> {
        shipment.setPickedUpAt(time);
        orderService.applyCarrierStatus(
            order, OrderStatus.SHIPPING, "Đơn vị vận chuyển đã lấy hàng" + tracking);
      }
      case Shipment.DELIVERED -> {
        shipment.setDeliveredAt(time);
        String cod =
            shipment.getCodAmount() != null && shipment.getCodAmount() > 0
                ? " - đã thu hộ COD "
                    + String.format(
                        Locale.forLanguageTag("vi-VN"), "%,.0fđ", shipment.getCodAmount())
                : "";
        orderService.applyCarrierStatus(
            order, OrderStatus.DELIVERED, "Giao hàng thành công" + cod + tracking);
      }
      case Shipment.FAILED ->
          orderService.applyCarrierStatus(
              order,
              OrderStatus.DELIVERY_FAILED,
              "Giao hàng thất bại"
                  + (note != null ? ": " + note : "")
                  + " - hàng hoàn về kho"
                  + tracking);
      default -> {
        // DELIVERING: chỉ cập nhật hành trình, hóa đơn vẫn "Đang giao"
      }
    }
    shipmentRepository.save(shipment);
    cacheRegistry.invalidate(CacheNames.ORDERS);
  }

  private static String describe(String status, String note) {
    String base =
        switch (status) {
          case Shipment.PICKED_UP -> "Đơn vị vận chuyển đã lấy hàng";
          case Shipment.DELIVERING -> "Đang vận chuyển";
          case Shipment.DELIVERED -> "Giao hàng thành công";
          case Shipment.FAILED -> "Giao hàng thất bại, hoàn hàng về cửa hàng";
          default -> Shipment.LABELS.getOrDefault(status, status);
        };
    return note == null ? base : base + ": " + note;
  }

  private static LocalDateTime parseTime(String time) {
    if (time == null || time.isBlank()) {
      return LocalDateTime.now();
    }
    try {
      return LocalDateTime.parse(time);
    } catch (DateTimeParseException e) {
      return LocalDateTime.now();
    }
  }

  private static String nz(String value) {
    return value == null ? "" : value;
  }
}
