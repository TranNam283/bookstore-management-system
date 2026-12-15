package com.bookstore.backend.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.anyDouble;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.any;
import static org.mockito.Mockito.doThrow;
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
import jakarta.persistence.EntityNotFoundException;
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

/**
 * Nhân viên chỉ làm các bước của cửa hàng: xác nhận đơn và hủy đơn khi chưa giao cho đơn vị vận
 * chuyển. "Đang giao" / "Giao thành công" do đơn vị vận chuyển báo về, nhân viên không tự chuyển.
 */
@ExtendWith(MockitoExtension.class)
@MockitoSettings(strictness = Strictness.LENIENT)
class OrderService_UpdateOrderStatusTest {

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
  private Payment momoPayment;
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
            .paymethod("momo")
            .status(1)
            .user(User.builder().id("u1").build())
            .items(new ArrayList<>(List.of(detail)))
            .total(300.0)
            .build();
    momoPayment =
        Payment.builder()
            .id("p1")
            .order(order)
            .paymethod("momo")
            .transactionId("tx123")
            .status(OrderService.PAYMENT_SUCCESS)
            .amount(300.0)
            .build();
    staff = User.builder().id("s1").fullname("Nhân viên A").role(1).build();

    when(orderRepository.findById("o1")).thenReturn(Optional.of(order));
    when(orderRepository.save(any())).thenAnswer(inv -> inv.getArgument(0));
    when(userRepository.findById("s1")).thenReturn(Optional.of(staff));
  }

  private void paidByMomo() {
    when(paymentRepository.findFirstByOrder_IdAndStatusOrderByCreatedAtDesc(
            "o1", OrderService.PAYMENT_SUCCESS))
        .thenReturn(Optional.of(momoPayment));
    when(paymentRepository.existsByOrder_IdAndStatus("o1", OrderService.PAYMENT_REFUND))
        .thenReturn(false);
  }

  @Test
  void orderNotFound_shouldThrow() {
    when(orderRepository.findById("missing")).thenReturn(Optional.empty());

    assertThrows(EntityNotFoundException.class, () -> orderService.updateOrderStatus("missing", 1));
  }

  // Chờ xác nhận -> Đã xác nhận: ghi nhân viên xác nhận và lịch sử
  @Test
  void confirm_shouldRecordStaffAndHistory() {
    order.setStatus(0);

    OrderDTO result = orderService.updateOrderStatus("o1", 1, "s1");

    assertEquals(1, result.getStatus());
    assertEquals("s1", result.getStaffId());
    assertNotNull(result.getConfirmedAt());
    assertEquals("STAFF", result.getHistory().get(0).getActor());
    assertEquals(10, book.getStock()); // xác nhận không đổi tồn kho
  }

  // "Đang giao", "Giao thành công", "Giao thất bại" do ĐVVC báo về: nhân viên bấm thì bị từ chối
  @Test
  void staff_cannotSetCarrierStatuses() {
    for (int[] step : new int[][] {{1, 2}, {2, 3}, {2, 6}}) {
      order.setStatus(step[0]);
      IllegalStateException ex =
          assertThrows(
              IllegalStateException.class,
              () -> orderService.updateOrderStatus("o1", step[1], "s1"));
      assertTrue(ex.getMessage().contains("đơn vị vận chuyển"), ex.getMessage());
      assertEquals(step[0], order.getStatus());
    }
    verify(exportReceiptService, never()).createForOrder(any(), any());
    verify(orderRepository, never()).save(any());
  }

  // Nhân viên hủy đơn đã thanh toán MoMo (chưa giao): hoàn kho, hoàn lượt voucher, hoàn tiền MoMo
  @Test
  void staffCancel_paidMomoOrder_shouldRestockReleaseVoucherAndRefund() {
    paidByMomo();

    OrderDTO result = orderService.updateOrderStatus("o1", 4, "s1", "Sách bị lỗi, hết hàng thay");

    assertEquals(4, result.getStatus());
    assertEquals(13, book.getStock());
    assertEquals("STAFF", result.getCancelledBy());
    assertEquals("Sách bị lỗi, hết hàng thay", result.getCancelReason());
    verify(voucherService).release("o1");
    verify(momoService).refund(eq("ORD123"), eq("tx123"), eq(300.0), anyString());

    ArgumentCaptor<Payment> saved = ArgumentCaptor.forClass(Payment.class);
    verify(paymentRepository).save(saved.capture());
    assertEquals(OrderService.PAYMENT_REFUND, saved.getValue().getStatus());
    assertEquals(300.0, saved.getValue().getAmount());
    assertEquals("tx123", saved.getValue().getTransactionId());
  }

  // Hủy đơn COD chưa giao: hoàn kho, không có giao dịch nào để hoàn tiền
  @Test
  void staffCancel_codOrder_shouldRestockWithoutRefund() {
    order.setPaymethod("cod");
    order.setStatus(0);

    orderService.updateOrderStatus("o1", 4, "s1");

    assertEquals(4, order.getStatus());
    assertEquals(13, book.getStock());
    assertEquals("Cửa hàng hủy đơn", order.getCancelReason());
    verify(momoService, never()).refund(anyString(), anyString(), anyDouble(), anyString());
    verify(paymentRepository, never()).save(any());
  }

  // Đã hoàn tiền rồi thì không hoàn lần nữa
  @Test
  void cancel_shouldNotRefundTwice() {
    paidByMomo();
    when(paymentRepository.existsByOrder_IdAndStatus("o1", OrderService.PAYMENT_REFUND))
        .thenReturn(true);

    orderService.updateOrderStatus("o1", 4, "s1");

    verify(momoService, never()).refund(anyString(), anyString(), anyDouble(), anyString());
  }

  // Hoàn tiền MoMo lỗi -> báo lỗi, đơn giữ nguyên (transaction rollback)
  @Test
  void refundFails_shouldThrow() {
    paidByMomo();
    doThrow(new IllegalStateException("Refund failed"))
        .when(momoService)
        .refund(anyString(), anyString(), anyDouble(), anyString());

    assertThrows(IllegalStateException.class, () -> orderService.updateOrderStatus("o1", 4, "s1"));
  }

  // Đơn đã giao cho ĐVVC thì không hủy được
  @Test
  void staffCancel_afterHandOverToCarrier_shouldBeRejected() {
    order.setStatus(2);

    IllegalStateException ex =
        assertThrows(IllegalStateException.class, () -> orderService.updateOrderStatus("o1", 4));
    assertTrue(ex.getMessage().contains("không thể hủy"));
    assertEquals(10, book.getStock());
  }

  // Hủy đơn đã có vận đơn nhưng ĐVVC chưa lấy hàng -> hủy luôn vận đơn
  @Test
  void staffCancel_withShipmentNotPickedUp_shouldCancelShipment() {
    order.setPaymethod("cod");
    Shipment shipment =
        Shipment.builder().order(order).trackingCode("VC1").status(Shipment.READY_TO_PICK).build();
    order.setShipment(shipment);

    orderService.updateOrderStatus("o1", 4, "s1", "Khách đổi địa chỉ");

    assertEquals(Shipment.CANCELLED, shipment.getStatus());
    assertEquals(Shipment.CANCELLED, shipment.getEvents().get(0).getStatus());
  }

  @Test
  void goingBackwards_shouldBeRejected() {
    order.setStatus(3);

    assertThrows(IllegalStateException.class, () -> orderService.updateOrderStatus("o1", 0));
    assertEquals(3, order.getStatus());
  }

  // Đơn MoMo chưa thanh toán: nhân viên không xác nhận được
  @Test
  void unpaidMomoOrder_cannotBeConfirmed() {
    order.setStatus(-1);

    IllegalStateException ex =
        assertThrows(
            IllegalStateException.class, () -> orderService.updateOrderStatus("o1", 1, "s1"));
    assertTrue(ex.getMessage().contains("chưa thanh toán"));
  }

  // Trả hàng bắt đầu từ yêu cầu của khách, nhân viên không tự chuyển "Trả hàng"
  @Test
  void returned_mustStartFromCustomerRequest() {
    order.setStatus(3);

    assertThrows(IllegalStateException.class, () -> orderService.updateOrderStatus("o1", 5, "s1"));
    assertEquals(10, book.getStock());
  }

  // Đơn đã kết thúc không đổi được nữa
  @Test
  void finishedOrders_cannotChange() {
    for (int status : new int[] {4, 5, 6}) {
      order.setStatus(status);
      assertThrows(IllegalStateException.class, () -> orderService.updateOrderStatus("o1", 1));
    }
  }

  @Test
  void invalidStatus_shouldBeRejected() {
    assertThrows(IllegalArgumentException.class, () -> orderService.updateOrderStatus("o1", 9));
  }
}
