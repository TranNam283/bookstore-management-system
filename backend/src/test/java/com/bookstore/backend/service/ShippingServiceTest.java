package com.bookstore.backend.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.contains;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.bookstore.backend.cache.DataCacheRegistry;
import com.bookstore.backend.dto.ShippingWebhookRequest;
import com.bookstore.backend.entities.Order;
import com.bookstore.backend.entities.Shipment;
import com.bookstore.backend.entities.User;
import com.bookstore.backend.repository.OrderRepository;
import com.bookstore.backend.repository.ShipmentRepository;
import com.bookstore.backend.repository.UserRepository;
import com.bookstore.backend.utils.OrderStatus;
import jakarta.persistence.EntityNotFoundException;
import java.time.LocalDateTime;
import java.util.Optional;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.Spy;
import org.mockito.junit.jupiter.MockitoExtension;
import org.mockito.junit.jupiter.MockitoSettings;
import org.mockito.quality.Strictness;

/** Tạo vận đơn (cửa hàng -> ĐVVC) và webhook ĐVVC báo trạng thái về (ĐVVC -> cửa hàng). */
@ExtendWith(MockitoExtension.class)
@MockitoSettings(strictness = Strictness.LENIENT)
class ShippingServiceTest {

  @Mock private OrderRepository orderRepository;
  @Mock private ShipmentRepository shipmentRepository;
  @Mock private UserRepository userRepository;
  @Mock private OrderService orderService;
  @Spy private DataCacheRegistry cacheRegistry = new DataCacheRegistry();

  @InjectMocks private ShippingService shippingService;

  private Order order;
  private User staff;

  @BeforeEach
  void setUp() {
    order =
        Order.builder()
            .id("o1")
            .orderCode("ORD123")
            .paymethod("cod")
            .status(OrderStatus.CONFIRMED)
            .total(300_000.0)
            .build();
    staff = User.builder().id("s1").fullname("Nhân viên kho").role(2).build();
    when(orderRepository.findById("o1")).thenReturn(Optional.of(order));
    when(orderRepository.save(any())).thenAnswer(inv -> inv.getArgument(0));
    when(userRepository.findById("s1")).thenReturn(Optional.of(staff));
    when(shipmentRepository.save(any())).thenAnswer(inv -> inv.getArgument(0));
  }

  // ===================================================== tạo vận đơn

  @Test
  void createShipment_shouldGetTrackingCodeAndKeepOrderConfirmed() {
    shippingService.createShipment("o1", "s1");

    ArgumentCaptor<Shipment> saved = ArgumentCaptor.forClass(Shipment.class);
    verify(shipmentRepository).save(saved.capture());
    Shipment shipment = saved.getValue();
    assertTrue(shipment.getTrackingCode().matches("VC\\d{12}"), shipment.getTrackingCode());
    assertEquals(Shipment.READY_TO_PICK, shipment.getStatus());
    assertEquals(300_000.0, shipment.getCodAmount()); // COD: ĐVVC thu hộ tổng tiền
    assertEquals(staff, shipment.getCreatedBy());
    assertEquals(1, shipment.getEvents().size());
    // hóa đơn vẫn "Đã xác nhận" (chờ lấy hàng) cho tới khi ĐVVC báo đã lấy hàng
    assertEquals(OrderStatus.CONFIRMED, order.getStatus());
    assertEquals("STAFF", order.getHistory().get(0).getActor());
    verify(orderService, never()).applyCarrierStatus(any(), anyInt(), anyString());
  }

  @Test
  void createShipment_paidOnline_shouldNotCollectCod() {
    order.setPaymethod("momo");

    shippingService.createShipment("o1", "s1");

    ArgumentCaptor<Shipment> saved = ArgumentCaptor.forClass(Shipment.class);
    verify(shipmentRepository).save(saved.capture());
    assertEquals(0.0, saved.getValue().getCodAmount());
  }

  @Test
  void createShipment_onlyForConfirmedOrders_once() {
    order.setStatus(OrderStatus.PENDING);
    assertThrows(IllegalStateException.class, () -> shippingService.createShipment("o1", "s1"));

    order.setStatus(OrderStatus.CONFIRMED);
    order.setShipment(
        Shipment.builder().trackingCode("VC1").status(Shipment.READY_TO_PICK).build());
    assertThrows(IllegalStateException.class, () -> shippingService.createShipment("o1", "s1"));
    verify(shipmentRepository, never()).save(any());
  }

  // ===================================================== webhook ĐVVC

  private Shipment shipment(String status) {
    Shipment shipment =
        Shipment.builder()
            .order(order)
            .carrier(ShippingService.CARRIER_NAME)
            .trackingCode("VC2612150001")
            .status(status)
            .codAmount(300_000.0)
            .build();
    order.setShipment(shipment);
    when(shipmentRepository.findByTrackingCode("VC2612150001")).thenReturn(Optional.of(shipment));
    return shipment;
  }

  private ShippingWebhookRequest event(String status) {
    return shippingService.sign(
        ShippingWebhookRequest.builder()
            .trackingCode("VC2612150001")
            .status(status)
            .location("Bưu cục Quận 1")
            .time("2026-12-15T10:00:00")
            .build());
  }

  // Lấy hàng -> hóa đơn "Đang giao"
  @Test
  void webhook_pickedUp_shouldMoveOrderToShipping() {
    Shipment shipment = shipment(Shipment.READY_TO_PICK);

    shippingService.handleWebhook(event(Shipment.PICKED_UP));

    assertEquals(Shipment.PICKED_UP, shipment.getStatus());
    assertNotNull(shipment.getPickedUpAt());
    assertEquals(Shipment.PICKED_UP, shipment.getEvents().get(0).getStatus());
    assertEquals("Bưu cục Quận 1", shipment.getEvents().get(0).getLocation());
    verify(orderService).applyCarrierStatus(eq(order), eq(OrderStatus.SHIPPING), anyString());
  }

  // Giờ ĐVVC chỉ chính xác tới giây: lấy hàng trong cùng giây với lúc tạo vận đơn vẫn phải đứng sau
  @Test
  void webhook_sameSecondAsPreviousEvent_shouldKeepJourneyOrder() {
    Shipment shipment = shipment(Shipment.READY_TO_PICK);
    LocalDateTime created = LocalDateTime.of(2026, 12, 15, 10, 0, 0, 523_000_000);
    shipment.addEvent(Shipment.READY_TO_PICK, "Tạo vận đơn", "Kho cửa hàng", created);

    shippingService.handleWebhook(event(Shipment.PICKED_UP)); // time = 10:00:00 (sớm hơn .523)

    LocalDateTime pickedUp = shipment.getEvents().get(1).getCreatedAt();
    assertEquals(Shipment.PICKED_UP, shipment.getEvents().get(1).getStatus());
    assertTrue(pickedUp.isAfter(created));
  }

  // Giao thành công -> hóa đơn "Giao thành công", ghi chú tiền thu hộ
  @Test
  void webhook_delivered_shouldMoveOrderToDelivered() {
    Shipment shipment = shipment(Shipment.DELIVERING);

    shippingService.handleWebhook(event(Shipment.DELIVERED));

    assertEquals(Shipment.DELIVERED, shipment.getStatus());
    assertNotNull(shipment.getDeliveredAt());
    verify(orderService)
        .applyCarrierStatus(eq(order), eq(OrderStatus.DELIVERED), contains("thu hộ COD"));
  }

  @Test
  void webhook_failed_shouldMoveOrderToDeliveryFailed() {
    shipment(Shipment.PICKED_UP);

    shippingService.handleWebhook(
        shippingService.sign(
            event(Shipment.FAILED).toBuilder().note("Khách không nghe máy 3 lần").build()));

    verify(orderService)
        .applyCarrierStatus(
            eq(order), eq(OrderStatus.DELIVERY_FAILED), contains("Khách không nghe máy"));
  }

  // Cập nhật hành trình (đang trung chuyển): chỉ thêm dòng hành trình, hóa đơn không đổi
  @Test
  void webhook_delivering_shouldOnlyAddTrackingEvent() {
    Shipment shipment = shipment(Shipment.PICKED_UP);

    shippingService.handleWebhook(event(Shipment.DELIVERING));
    shippingService.handleWebhook(event(Shipment.DELIVERING));

    assertEquals(2, shipment.getEvents().size());
    verify(orderService, never()).applyCarrierStatus(any(), anyInt(), anyString());
  }

  // Không có khóa bí mật thì không giả mạo được "giao thành công"
  @Test
  void webhook_badSignature_shouldBeRejected() {
    Shipment shipment = shipment(Shipment.DELIVERING);
    ShippingWebhookRequest forged = event(Shipment.DELIVERED).toBuilder().signature("abc").build();

    assertThrows(IllegalArgumentException.class, () -> shippingService.handleWebhook(forged));
    assertEquals(Shipment.DELIVERING, shipment.getStatus());
    verify(orderService, never()).applyCarrierStatus(any(), anyInt(), anyString());
  }

  // Sửa nội dung sau khi ký (đổi trạng thái) -> chữ ký không còn đúng
  @Test
  void webhook_tamperedPayload_shouldBeRejected() {
    shipment(Shipment.PICKED_UP);
    ShippingWebhookRequest tampered =
        event(Shipment.DELIVERING).toBuilder().status(Shipment.DELIVERED).build();

    assertThrows(IllegalArgumentException.class, () -> shippingService.handleWebhook(tampered));
  }

  // Chưa lấy hàng mà báo giao thành công -> sai quy trình
  @Test
  void webhook_skippingSteps_shouldBeRejected() {
    shipment(Shipment.READY_TO_PICK);

    assertThrows(
        IllegalStateException.class,
        () -> shippingService.handleWebhook(event(Shipment.DELIVERED)));
  }

  // ĐVVC gửi lại cùng trạng thái (retry webhook) -> bỏ qua
  @Test
  void webhook_retrySameStatus_shouldBeIgnored() {
    Shipment shipment = shipment(Shipment.DELIVERED);

    shippingService.handleWebhook(event(Shipment.DELIVERED));

    assertEquals(0, shipment.getEvents().size());
    verify(orderService, never()).applyCarrierStatus(any(), anyInt(), anyString());
  }

  @Test
  void webhook_unknownTrackingCode_shouldBeNotFound() {
    ShippingWebhookRequest request =
        shippingService.sign(
            ShippingWebhookRequest.builder()
                .trackingCode("VC000")
                .status(Shipment.PICKED_UP)
                .build());

    assertThrows(EntityNotFoundException.class, () -> shippingService.handleWebhook(request));
  }
}
