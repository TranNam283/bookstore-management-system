package com.bookstore.backend.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.bookstore.backend.cache.DataCacheRegistry;
import com.bookstore.backend.dto.OrderDTO;
import com.bookstore.backend.dto.OrderDetailDTO;
import com.bookstore.backend.entities.Book;
import com.bookstore.backend.entities.Order;
import com.bookstore.backend.entities.OrderDetail;
import com.bookstore.backend.entities.Promotion;
import com.bookstore.backend.entities.PromotionProgram;
import com.bookstore.backend.entities.User;
import com.bookstore.backend.entities.Voucher;
import com.bookstore.backend.repository.BookRepository;
import com.bookstore.backend.repository.CartRepository;
import com.bookstore.backend.repository.OrderRepository;
import com.bookstore.backend.repository.PaymentRepository;
import com.bookstore.backend.repository.UserRepository;
import com.bookstore.backend.service.PromotionService.AppliedDiscount;
import com.bookstore.backend.service.VoucherService.VoucherQuote;
import com.bookstore.backend.utils.ValidationUtils;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentMatchers;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.MockedStatic;
import org.mockito.Mockito;
import org.mockito.Spy;
import org.mockito.junit.jupiter.MockitoExtension;
import org.mockito.junit.jupiter.MockitoSettings;
import org.mockito.quality.Strictness;

/** Tạo hóa đơn có khuyến mãi sản phẩm + voucher; hủy hóa đơn hoàn lượt voucher. */
@ExtendWith(MockitoExtension.class)
@MockitoSettings(strictness = Strictness.LENIENT)
class OrderService_PromotionVoucherTest {

  @Mock private OrderRepository orderRepository;
  @Mock private UserRepository userRepository;
  @Mock private BookRepository bookRepository;
  @Mock private CartRepository cartRepository;
  @Mock private PaymentRepository paymentRepository;
  @Mock private MomoService momoService;
  @Mock private StockService stockService;
  @Mock private ExportReceiptService exportReceiptService;
  @Mock private PromotionService promotionService;
  @Mock private VoucherService voucherService;
  @Spy private DataCacheRegistry cacheRegistry = new DataCacheRegistry();

  @InjectMocks private OrderService orderService;

  private User user;
  private Book book;
  private Voucher voucher;
  private OrderDTO request;

  private static PromotionProgram christmas() {
    return PromotionProgram.builder().id("g1").code("KM-GS").name("KM Giáng sinh").build();
  }

  @BeforeEach
  void setup() {
    user = User.builder().id("u1").email("khach@gmail.com").build();
    book =
        Book.builder().id("b1").title("Harry Potter").price(200.0).discount(0.0).stock(50).build();
    voucher = Voucher.builder().id("v1").code("SALE50").build();

    OrderDetailDTO line = new OrderDetailDTO();
    line.setBookId("b1");
    line.setQuantity(2);

    request = new OrderDTO();
    request.setFullname("Nguyen Van A");
    request.setPhone("0123456789");
    request.setSpeaddress("1 Le Loi");
    request.setCity("HCM");
    request.setWard("Ben Nghe");
    request.setPaymethod("cod");
    request.setItems(List.of(line));
    request.setVoucherCode("sale50");

    when(userRepository.findById("u1")).thenReturn(Optional.of(user));
    when(bookRepository.findById("b1")).thenReturn(Optional.of(book));
    when(cartRepository.findByUserId("u1")).thenReturn(Optional.empty());
    when(orderRepository.save(any()))
        .thenAnswer(
            inv -> {
              Order o = inv.getArgument(0);
              o.setId("o1");
              return o;
            });
    // chương trình khuyến mãi đang chạy giảm 30 / cuốn
    when(promotionService.discountFor(any(Book.class)))
        .thenReturn(new AppliedDiscount(30, "p1", "KM Giáng sinh"));
    when(promotionService.getReference("p1"))
        .thenReturn(Promotion.builder().id("p1").scope("CATEGORY").program(christmas()).build());
  }

  // 2 cuốn x 200 = 400; giảm KM 2 x 30 = 60; voucher giảm 50 trên 340 -> tổng 290
  @Test
  void createOrder_shouldApplyPromotionThenVoucher() {
    when(voucherService.validate("sale50", "u1", 340.0)).thenReturn(new VoucherQuote(voucher, 50));

    try (MockedStatic<ValidationUtils> mocked = Mockito.mockStatic(ValidationUtils.class)) {
      mocked.when(() -> ValidationUtils.validatePhone(anyString())).thenReturn(true);
      OrderDTO result = orderService.createOrder(request, "u1");

      assertEquals(400.0, result.getSubtotal());
      assertEquals(60.0, result.getDiscountTotal());
      assertEquals("SALE50", result.getVoucherCode());
      assertEquals(50.0, result.getVoucherDiscount());
      assertEquals(290.0, result.getTotal());
      assertEquals("KM Giáng sinh", result.getItems().get(0).getPromotionName());
      assertEquals(30.0, result.getItems().get(0).getDiscount());
      verify(voucherService).recordUsage(any(Order.class), eq(voucher), eq(50.0), eq(user));
    }
  }

  // 400 - KM sản phẩm 60 = 340; KM hóa đơn giảm 20 -> 320; voucher tính trên 320, giảm 50 -> 270
  @Test
  void createOrder_shouldApplyProductThenOrderPromotionThenVoucher() {
    when(promotionService.orderDiscountFor(340.0))
        .thenReturn(new AppliedDiscount(20, "p-hd", "Đơn từ 300 giảm 20"));
    when(promotionService.getReference("p-hd"))
        .thenReturn(
            Promotion.builder()
                .id("p-hd")
                .scope("ORDER")
                .discountType("FIXED")
                .discountValue(20.0)
                .minOrderValue(300.0)
                .program(christmas())
                .build());
    when(voucherService.validate("sale50", "u1", 320.0)).thenReturn(new VoucherQuote(voucher, 50));

    try (MockedStatic<ValidationUtils> mocked = Mockito.mockStatic(ValidationUtils.class)) {
      mocked.when(() -> ValidationUtils.validatePhone(anyString())).thenReturn(true);
      OrderDTO result = orderService.createOrder(request, "u1");

      assertEquals(60.0, result.getDiscountTotal());
      assertEquals(20.0, result.getOrderDiscount());
      // tên trên hóa đơn: chương trình + mức giảm theo hóa đơn
      assertEquals("KM Giáng sinh - Đơn từ 300đ giảm 20đ", result.getOrderPromotionName());
      assertEquals(50.0, result.getVoucherDiscount());
      assertEquals(270.0, result.getTotal());
    }

    Map<String, Object> quote = orderService.quote(request.getItems(), "sale50", "u1");
    assertEquals(20.0, quote.get("orderDiscount"));
    assertEquals(270.0, quote.get("total"));
  }

  // Mã không hợp lệ -> không tạo hóa đơn
  @Test
  void createOrder_shouldFailWhenVoucherInvalid() {
    when(voucherService.validate(anyString(), anyString(), ArgumentMatchers.anyDouble()))
        .thenThrow(new IllegalArgumentException("Mã giảm giá đã hết hạn"));

    try (MockedStatic<ValidationUtils> mocked = Mockito.mockStatic(ValidationUtils.class)) {
      mocked.when(() -> ValidationUtils.validatePhone(anyString())).thenReturn(true);
      assertThrows(IllegalArgumentException.class, () -> orderService.createOrder(request, "u1"));
      verify(orderRepository, never()).save(any());
    }
  }

  // Báo giá ở trang thanh toán: mã sai không ném lỗi mà trả lý do
  @Test
  void quote_shouldReturnVoucherErrorMessage() {
    when(voucherService.validate("sale50", "u1", 340.0))
        .thenThrow(new IllegalArgumentException("Đơn hàng chưa đạt giá trị tối thiểu"));
    Map<String, Object> quote = orderService.quote(request.getItems(), "sale50", "u1");
    assertEquals(400.0, quote.get("subtotal"));
    assertEquals(60.0, quote.get("discountTotal"));
    assertEquals(0.0, quote.get("voucherDiscount"));
    assertEquals(340.0, quote.get("total"));
    assertEquals("Đơn hàng chưa đạt giá trị tối thiểu", quote.get("voucherError"));
  }

  // Hủy hóa đơn -> hoàn kho + hoàn lượt voucher
  @Test
  void cancelOrder_shouldReleaseVoucher() {
    Order order =
        Order.builder()
            .id("o1")
            .orderCode("ABC123")
            .status(0)
            .paymethod("cod")
            .user(user)
            .voucher(voucher)
            .voucherCode("SALE50")
            .voucherDiscount(50.0)
            .build();
    OrderDetail d =
        OrderDetail.builder()
            .book(book)
            .order(order)
            .quantity(2)
            .price(200.0)
            .discount(30.0)
            .build();
    order.setItems(new ArrayList<>(List.of(d)));
    order.recalculateTotals();
    when(orderRepository.findById("o1")).thenReturn(Optional.of(order));

    orderService.updateOrderStatus("o1", 4);

    verify(voucherService).release("o1");
    assertEquals(52, book.getStock());
  }
}
