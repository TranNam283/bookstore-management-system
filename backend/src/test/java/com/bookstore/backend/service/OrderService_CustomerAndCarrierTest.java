package com.bookstore.backend.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyDouble;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.bookstore.backend.cache.DataCacheRegistry;
import com.bookstore.backend.dto.OrderDTO;
import com.bookstore.backend.entities.Book;
import com.bookstore.backend.entities.Order;
import com.bookstore.backend.entities.OrderDetail;
import com.bookstore.backend.entities.Payment;
import com.bookstore.backend.entities.Shipment;
import com.bookstore.backend.entities.User;
import com.bookstore.backend.repository.BookRepository;
import com.bookstore.backend.repository.CartRepository;
import com.bookstore.backend.repository.OrderRepository;
import com.bookstore.backend.repository.PaymentRepository;
import com.bookstore.backend.repository.UserRepository;
import com.bookstore.backend.utils.OrderStatus;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;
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

/** Khách tự hủy / yêu cầu trả hàng; đơn vị vận chuyển báo trạng thái; hệ thống hủy đơn quá hạn. */
@ExtendWith(MockitoExtension.class)
@MockitoSettings(strictness = Strictness.LENIENT)
class OrderService_CustomerAndCarrierTest {

  @Mock private PromotionService promotionService;
  @Mock private VoucherService voucherService;
  @Mock private OrderRepository orderRepository;
  @Mock private UserRepository userRepository;
  @Mock private BookRepository bookRepository;
  @Mock private CartRepository cartRepository;
  @Mock private PaymentRepository paymentRepository;
  @Mock private MomoService momoService;
  @Mock private StockService stockService;
  @Mock private ExportReceiptService exportReceiptService;

  @Spy private DataCacheRegistry cacheRegistry = new DataCacheRegistry();

  @InjectMocks private OrderService orderService;

  private Order order;
  private Book book;
  private User staff;

  @BeforeEach
  void setup() {
    book = Book.builder().id("b1").title("Java Book").stock(10).build();
    OrderDetail detail =
        OrderDetail.builder().id("d1").book(book).quantity(3).price(100.0).discount(0.0).build();
    order =
        Order.builder()
            .id("o1")
            .orderCode("ORD123")
            .paymethod("cod")
            .status(0)
            .user(User.builder().id("u1").build())
            .items(new ArrayList<>(List.of(detail)))
            .total(300.0)
            .createdAt(LocalDateTime.now().minusDays(3))
            .build();
    staff = User.builder().id("s1").fullname("Nhân viên A").role(1).build();

    when(orderRepository.findByUserIdAndOrderCode("u1", "ORD123")).thenReturn(Optional.of(order));
    when(orderRepository.findById("o1")).thenReturn(Optional.of(order));
    when(orderRepository.save(any())).thenAnswer(inv -> inv.getArgument(0));
    when(userRepository.findById("s1")).thenReturn(Optional.of(staff));
  }

  // ===================================================== khách hủy đơn

  // Chờ xác nhận (COD đã trừ kho) -> khách hủy: hoàn kho, hoàn lượt voucher, ghi lý do
  @Test
  void customerCancel_pendingOrder_shouldRestockAndReleaseVoucher() {
    OrderDTO result = orderService.cancelByCustomer("u1", "ORD123", "Đổi ý, không muốn mua nữa");

    assertEquals(4, result.getStatus());
    assertEquals("CUSTOMER", result.getCancelledBy());
    assertEquals("Đổi ý, không muốn mua nữa", result.getCancelReason());
    assertEquals(13, book.getStock());
    verify(voucherService).release("o1");
    assertEquals("CUSTOMER", result.getHistory().get(0).getActor());
    assertTrue(result.getHistory().get(0).getNote().startsWith("Khách hàng hủy đơn"));
  }

  // Chờ thanh toán (MoMo chưa trừ kho) -> khách hủy: không cộng kho
  @Test
  void customerCancel_awaitingPayment_shouldNotTouchStock() {
    order.setPaymethod("momo");
    order.setStatus(-1);

    orderService.cancelByCustomer("u1", "ORD123", "Muốn đổi phương thức thanh toán");

    assertEquals(4, order.getStatus());
    assertEquals(10, book.getStock());
    verify(momoService, never()).refund(anyString(), anyString(), anyDouble(), anyString());
  }

  // Cửa hàng đã xác nhận / đã giao cho ĐVVC -> khách không tự hủy được
  @Test
  void customerCancel_afterConfirmation_shouldBeRejected() {
    order.setStatus(1);
    IllegalStateException confirmed =
        assertThrows(
            IllegalStateException.class,
            () -> orderService.cancelByCustomer("u1", "ORD123", "Đổi ý"));
    assertTrue(confirmed.getMessage().contains("liên hệ cửa hàng"));

    order.setStatus(2);
    assertThrows(
        IllegalStateException.class, () -> orderService.cancelByCustomer("u1", "ORD123", "Đổi ý"));
    assertEquals(10, book.getStock());
  }

  @Test
  void customerCancel_requiresReason() {
    assertThrows(
        IllegalArgumentException.class, () -> orderService.cancelByCustomer("u1", "ORD123", " "));
    assertEquals(0, order.getStatus());
  }

  // ===================================================== yêu cầu trả hàng

  @Test
  void requestReturn_withinReturnWindow_shouldWaitForStaff() {
    order.setStatus(3);
    order.setDeliveredAt(LocalDateTime.now().minusDays(2));

    OrderDTO result = orderService.requestReturn("u1", "ORD123", "Sách bị lỗi in");

    assertEquals(3, result.getStatus()); // vẫn "Giao thành công" cho tới khi nhân viên duyệt
    assertEquals(OrderService.RETURN_REQUESTED, result.getReturnStatus());
    assertEquals("Sách bị lỗi in", result.getReturnReason());
    assertNotNull(result.getReturnRequestedAt());
    assertEquals(10, book.getStock());
  }

  @Test
  void requestReturn_afterReturnWindow_shouldBeRejected() {
    order.setStatus(3);
    order.setDeliveredAt(LocalDateTime.now().minusDays(8));

    IllegalStateException ex =
        assertThrows(
            IllegalStateException.class,
            () -> orderService.requestReturn("u1", "ORD123", "Không thích nữa"));
    assertTrue(ex.getMessage().contains("7 ngày"));
  }

  @Test
  void requestReturn_onlyForDeliveredOrders_andOnlyOnce() {
    order.setStatus(2);
    assertThrows(
        IllegalStateException.class, () -> orderService.requestReturn("u1", "ORD123", "Lỗi"));

    order.setStatus(3);
    order.setDeliveredAt(LocalDateTime.now());
    order.setReturnStatus(OrderService.RETURN_REJECTED);
    assertThrows(
        IllegalStateException.class, () -> orderService.requestReturn("u1", "ORD123", "Lỗi"));
  }

  // Duyệt trả hàng đơn COD: hoàn kho + hoàn lại tiền khách đã trả cho shipper
  @Test
  void approveReturn_codOrder_shouldRestockAndRefundCash() {
    order.setStatus(3);
    order.setReturnStatus(OrderService.RETURN_REQUESTED);
    order.setReturnReason("Sách bị lỗi in");
    Payment cod =
        Payment.builder()
            .order(order)
            .paymethod("cod")
            .amount(300.0)
            .transactionId("VC1")
            .status(OrderService.PAYMENT_SUCCESS)
            .build();
    when(paymentRepository.findFirstByOrder_IdAndStatusOrderByCreatedAtDesc(
            "o1", OrderService.PAYMENT_SUCCESS))
        .thenReturn(Optional.of(cod));

    OrderDTO result = orderService.approveReturn("o1", "s1");

    assertEquals(5, result.getStatus());
    assertEquals(OrderService.RETURN_APPROVED, result.getReturnStatus());
    assertEquals(13, book.getStock());
    verify(voucherService, never()).release(anyString()); // trả hàng không hoàn lượt voucher
    verify(momoService, never()).refund(anyString(), anyString(), anyDouble(), anyString());
    ArgumentCaptor<Payment> refund = ArgumentCaptor.forClass(Payment.class);
    verify(paymentRepository).save(refund.capture());
    assertEquals(OrderService.PAYMENT_REFUND, refund.getValue().getStatus());
    assertEquals("cod", refund.getValue().getPaymethod());
  }

  @Test
  void rejectReturn_shouldKeepDeliveredStatus() {
    order.setStatus(3);
    order.setReturnStatus(OrderService.RETURN_REQUESTED);

    OrderDTO result = orderService.rejectReturn("o1", "s1", "Sách đã qua sử dụng");

    assertEquals(3, result.getStatus());
    assertEquals(OrderService.RETURN_REJECTED, result.getReturnStatus());
    assertTrue(result.getHistory().get(0).getNote().contains("Sách đã qua sử dụng"));
    assertEquals(10, book.getStock());
  }

  @Test
  void approveReturn_withoutRequest_shouldBeRejected() {
    order.setStatus(3);
    assertThrows(IllegalStateException.class, () -> orderService.approveReturn("o1", "s1"));
  }

  // ===================================================== đơn vị vận chuyển báo về

  private Shipment shipment(String status) {
    Shipment s =
        Shipment.builder()
            .order(order)
            .trackingCode("VC1")
            .status(status)
            .codAmount(300.0)
            .createdBy(staff)
            .build();
    order.setShipment(s);
    return s;
  }

  // Giao thành công đơn COD: ghi nhận tiền ĐVVC đã thu hộ, lưu thời điểm giao
  @Test
  void carrierDelivered_codOrder_shouldRecordCollectedPayment() {
    order.setStatus(2);
    shipment(Shipment.DELIVERED);

    orderService.applyCarrierStatus(order, OrderStatus.DELIVERED, "Giao hàng thành công");

    assertEquals(3, order.getStatus());
    assertNotNull(order.getDeliveredAt());
    ArgumentCaptor<Payment> paid = ArgumentCaptor.forClass(Payment.class);
    verify(paymentRepository).save(paid.capture());
    assertEquals(OrderService.PAYMENT_SUCCESS, paid.getValue().getStatus());
    assertEquals(300.0, paid.getValue().getAmount());
    assertEquals("VC1", paid.getValue().getTransactionId());
    assertEquals("CARRIER", order.getHistory().get(0).getActor());
  }

  // Giao thất bại đơn MoMo đã trả tiền: hàng hoàn về kho + hoàn tiền
  @Test
  void carrierFailed_paidOrder_shouldRestockAndRefund() {
    order.setStatus(2);
    order.setPaymethod("momo");
    shipment(Shipment.FAILED);
    Payment momo =
        Payment.builder()
            .order(order)
            .paymethod("momo")
            .amount(300.0)
            .transactionId("tx1")
            .status(OrderService.PAYMENT_SUCCESS)
            .build();
    when(paymentRepository.findFirstByOrder_IdAndStatusOrderByCreatedAtDesc(
            "o1", OrderService.PAYMENT_SUCCESS))
        .thenReturn(Optional.of(momo));

    orderService.applyCarrierStatus(order, OrderStatus.DELIVERY_FAILED, "Giao hàng thất bại");

    assertEquals(6, order.getStatus());
    assertEquals(13, book.getStock());
    verify(momoService).refund(eq("ORD123"), eq("tx1"), eq(300.0), anyString());
    verify(voucherService, never()).release(anyString());
  }

  // ĐVVC không được nhảy cóc: chưa lấy hàng thì không báo giao thành công
  @Test
  void carrier_cannotSkipSteps() {
    order.setStatus(1);
    assertThrows(
        IllegalStateException.class,
        () -> orderService.applyCarrierStatus(order, OrderStatus.DELIVERED, "x"));
    order.setStatus(4);
    assertThrows(
        IllegalStateException.class,
        () -> orderService.applyCarrierStatus(order, OrderStatus.SHIPPING, "x"));
  }

  // ===================================================== hệ thống hủy đơn quá hạn thanh toán

  @Test
  void cancelExpiredPayments_shouldCancelUnpaidOrders() {
    order.setPaymethod("momo");
    order.setStatus(-1);
    when(orderRepository.findByStatusAndCreatedAtBefore(eq(-1), any(LocalDateTime.class)))
        .thenReturn(List.of(order));

    orderService.cancelExpiredPayments();

    assertEquals(4, order.getStatus());
    assertEquals("SYSTEM", order.getCancelledBy());
    assertTrue(order.getCancelReason().contains("Quá hạn thanh toán"));
    assertEquals(10, book.getStock()); // đơn MoMo chưa trừ kho
    verify(voucherService).release("o1");
  }

  // Hạn thanh toán hiển thị cho khách = lúc đặt + 15 phút
  @Test
  void awaitingPaymentOrder_shouldExposeDeadline() {
    order.setStatus(-1);
    LocalDateTime created = LocalDateTime.now().minusMinutes(5);
    order.setCreatedAt(created);

    OrderDTO dto = orderService.toDTO(order);

    assertEquals(created.plusMinutes(15), dto.getPaymentExpiresAt());
    assertTrue(!orderService.isPaymentExpired(dto));
  }
}
