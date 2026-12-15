package com.bookstore.backend.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyDouble;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.bookstore.backend.cache.DataCacheRegistry;
import com.bookstore.backend.entities.Book;
import com.bookstore.backend.entities.Cart;
import com.bookstore.backend.entities.Order;
import com.bookstore.backend.entities.OrderDetail;
import com.bookstore.backend.entities.Payment;
import com.bookstore.backend.entities.User;
import com.bookstore.backend.repository.BookRepository;
import com.bookstore.backend.repository.CartRepository;
import com.bookstore.backend.repository.OrderRepository;
import com.bookstore.backend.repository.PaymentRepository;
import com.bookstore.backend.repository.UserRepository;
import com.bookstore.backend.service.OrderService.PaymentOutcome;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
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
 * Kết quả thanh toán MoMo (IPN / redirect / trang giả lập): chỉ tin kết quả có chữ ký hợp lệ, thành
 * công thì đơn sang "Chờ xác nhận", thất bại thì vẫn chờ thanh toán; báo lại nhiều lần chỉ xử lý 1
 * lần.
 */
@ExtendWith(MockitoExtension.class)
@MockitoSettings(strictness = Strictness.LENIENT)
class OrderService_MomoPaymentTest {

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
            .status(-1)
            .user(User.builder().id("u1").build())
            .items(new ArrayList<>(List.of(detail)))
            .total(300.0)
            .createdAt(LocalDateTime.now().minusMinutes(2))
            .build();
    when(momoService.verifySignature(any())).thenReturn(true);
    when(orderRepository.findByOrderCode("ORD123")).thenReturn(Optional.of(order));
    when(orderRepository.save(any())).thenAnswer(inv -> inv.getArgument(0));
  }

  private static Map<String, String> result(String resultCode, String amount) {
    Map<String, String> p = new HashMap<>();
    p.put("orderId", "ORD123_1734000000000");
    p.put("resultCode", resultCode);
    p.put("amount", amount);
    p.put("transId", "4088878653");
    p.put("message", "0".equals(resultCode) ? "Thành công." : "Giao dịch bị từ chối.");
    p.put("signature", "sig");
    return p;
  }

  // Thanh toán thành công: lưu giao dịch, trừ kho, ghi thẻ kho, xóa giỏ, chuyển "Chờ xác nhận"
  @Test
  void paid_shouldMoveToPendingAndDeductStock() {
    Cart cart = new Cart();
    when(cartRepository.findByUserId("u1")).thenReturn(Optional.of(cart));

    var r = orderService.handleMomoResult(result("0", "300"));

    assertEquals(PaymentOutcome.PAID, r.outcome());
    assertEquals("ORD123", r.orderCode());
    assertEquals(0, order.getStatus());
    assertEquals(7, book.getStock());
    ArgumentCaptor<Payment> paid = ArgumentCaptor.forClass(Payment.class);
    verify(paymentRepository).save(paid.capture());
    assertEquals("4088878653", paid.getValue().getTransactionId());
    assertEquals(300.0, paid.getValue().getAmount());
    verify(stockService)
        .record(
            eq(book),
            eq(-3),
            eq(StockService.SALE),
            eq("ORDER"),
            eq("o1"),
            eq("ORD123"),
            any(),
            anyString());
    verify(cartRepository).delete(cart);
    assertEquals("PAYMENT", order.getHistory().get(0).getActor());
  }

  // Chữ ký sai (ai đó tự gọi API giả kết quả thanh toán) -> từ chối, đơn không đổi
  @Test
  void invalidSignature_shouldBeRejected() {
    when(momoService.verifySignature(any())).thenReturn(false);

    assertThrows(
        IllegalArgumentException.class, () -> orderService.handleMomoResult(result("0", "300")));
    assertEquals(-1, order.getStatus());
    verify(paymentRepository, never()).save(any());
  }

  // Số tiền không khớp hóa đơn -> từ chối
  @Test
  void amountMismatch_shouldBeRejected() {
    assertThrows(
        IllegalArgumentException.class, () -> orderService.handleMomoResult(result("0", "1000")));
    assertEquals(-1, order.getStatus());
  }

  // Khách hủy giao dịch trên MoMo: đơn vẫn chờ thanh toán (thanh toán lại được tới khi hết hạn)
  @Test
  void failed_shouldKeepAwaitingPayment() {
    var r = orderService.handleMomoResult(result("1006", "300"));

    assertEquals(PaymentOutcome.FAILED, r.outcome());
    assertEquals(-1, order.getStatus());
    assertEquals(10, book.getStock());
    verify(paymentRepository, never()).save(any());
  }

  // MoMo báo 2 lần (IPN + redirect): lần sau không trừ kho / lưu giao dịch lần nữa
  @Test
  void duplicateNotification_shouldBeProcessedOnce() {
    order.setStatus(0);
    when(paymentRepository.existsByOrder_IdAndStatus("o1", OrderService.PAYMENT_SUCCESS))
        .thenReturn(true);

    var r = orderService.handleMomoResult(result("0", "300"));

    assertEquals(PaymentOutcome.PAID, r.outcome());
    assertEquals(10, book.getStock());
    verify(paymentRepository, never()).save(any());
  }

  // Sách hết trong lúc khách thanh toán: hủy đơn và hoàn tiền ngay
  @Test
  void paidButOutOfStock_shouldCancelAndRefund() {
    book.setStock(2);
    Payment saved =
        Payment.builder()
            .order(order)
            .paymethod("momo")
            .amount(300.0)
            .transactionId("4088878653")
            .status(OrderService.PAYMENT_SUCCESS)
            .build();
    when(paymentRepository.findFirstByOrder_IdAndStatusOrderByCreatedAtDesc(
            "o1", OrderService.PAYMENT_SUCCESS))
        .thenReturn(Optional.of(saved));

    var r = orderService.handleMomoResult(result("0", "300"));

    assertEquals(PaymentOutcome.OUT_OF_STOCK, r.outcome());
    assertEquals(4, order.getStatus());
    assertEquals("PAYMENT", order.getCancelledBy());
    assertEquals(2, book.getStock());
    verify(momoService).refund(eq("ORD123"), eq("4088878653"), eq(300.0), anyString());
  }

  // Tiền về sau khi đơn đã bị hủy (quá hạn): ghi nhận rồi hoàn tiền, đơn vẫn "Đã hủy"
  @Test
  void latePaymentAfterCancel_shouldBeRefunded() {
    order.setStatus(4);
    Payment saved =
        Payment.builder()
            .order(order)
            .paymethod("momo")
            .amount(300.0)
            .transactionId("4088878653")
            .status(OrderService.PAYMENT_SUCCESS)
            .build();
    when(paymentRepository.findFirstByOrder_IdAndStatusOrderByCreatedAtDesc(
            "o1", OrderService.PAYMENT_SUCCESS))
        .thenReturn(Optional.of(saved));

    var r = orderService.handleMomoResult(result("0", "300"));

    assertEquals(PaymentOutcome.LATE_REFUNDED, r.outcome());
    assertEquals(4, order.getStatus());
    assertEquals(10, book.getStock());
    verify(momoService).refund(anyString(), anyString(), anyDouble(), anyString());
  }
}
