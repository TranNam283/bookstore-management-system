package com.bookstore.backend.controller;

import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.bookstore.backend.dto.MomoResponse;
import com.bookstore.backend.dto.OrderDTO;
import com.bookstore.backend.service.MomoService;
import com.bookstore.backend.service.OrderService;
import com.bookstore.backend.service.OrderService.PaymentOutcome;
import com.bookstore.backend.service.OrderService.PaymentResult;
import java.time.LocalDateTime;
import java.util.Map;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentMatchers;
import org.mockito.Mockito;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.boot.test.mock.mockito.MockBean;
import org.springframework.http.MediaType;
import org.springframework.security.test.context.support.WithMockUser;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;

@WebMvcTest(MomoController.class)
@ActiveProfiles("test")
@WithMockUser
class MomoControllerTest {

  @Autowired private MockMvc mockMvc;

  @MockBean private MomoService momoService;

  @MockBean private OrderService orderService;

  private OrderDTO order;

  @BeforeEach
  void setUp() {
    order =
        OrderDTO.builder()
            .orderCode("ORD123")
            .fullname("Nguyen Van A")
            .status(-1)
            .total(150000d)
            .createdAt(LocalDateTime.now())
            .paymentExpiresAt(LocalDateTime.now().plusMinutes(15))
            .build();
    Mockito.when(orderService.getOrderByOrderCode("ORD123")).thenReturn(order);
    Mockito.when(momoService.isSimulator()).thenReturn(true);
  }

  // Đơn đang chờ thanh toán -> tạo yêu cầu thanh toán, trả payUrl
  @Test
  void payWithMomo_success() throws Exception {
    Mockito.when(momoService.createPayment(order))
        .thenReturn(
            MomoResponse.builder()
                .payUrl("http://localhost:5173/payment/momo-simulator?orderCode=ORD123")
                .resultCode(0)
                .build());

    mockMvc
        .perform(post("/api/payment/momo/qr/{orderCode}", "ORD123").with(csrf()))
        .andExpect(status().isOk())
        .andExpect(
            jsonPath("$.payUrl")
                .value("http://localhost:5173/payment/momo-simulator?orderCode=ORD123"))
        .andExpect(jsonPath("$.resultCode").value(0));
  }

  // Đơn đã thanh toán / đã hủy thì không tạo yêu cầu thanh toán nữa
  @Test
  void payWithMomo_orderNotAwaitingPayment_shouldBeConflict() throws Exception {
    order.setStatus(0);

    mockMvc
        .perform(post("/api/payment/momo/qr/{orderCode}", "ORD123").with(csrf()))
        .andExpect(status().isConflict());
    Mockito.verify(momoService, Mockito.never()).createPayment(ArgumentMatchers.any());
  }

  @Test
  void payWithMomo_expired_shouldBeConflict() throws Exception {
    Mockito.when(orderService.isPaymentExpired(order)).thenReturn(true);

    mockMvc
        .perform(post("/api/payment/momo/qr/{orderCode}", "ORD123").with(csrf()))
        .andExpect(status().isConflict())
        .andExpect(jsonPath("$.message").value("Đơn hàng đã quá hạn thanh toán, vui lòng đặt lại"));
  }

  // MoMo chuyển khách về: thanh toán thành công -> trang kết quả
  @Test
  void redirect_paid_shouldGoToSuccessPage() throws Exception {
    Mockito.when(orderService.handleMomoResult(ArgumentMatchers.anyMap()))
        .thenReturn(new PaymentResult(PaymentOutcome.PAID, "ORD123"));

    mockMvc
        .perform(
            get("/api/payment/momo/redirect")
                .param("resultCode", "0")
                .param("orderId", "ORD123_1734000000000")
                .param("transId", "123")
                .param("signature", "abc"))
        .andExpect(status().isFound())
        .andExpect(
            header()
                .string(
                    "Location",
                    "http://localhost:5173/order-result?result=successful&orderCode=ORD123"));
  }

  @Test
  void redirect_failed_shouldGoToPaymentFailedPage() throws Exception {
    Mockito.when(orderService.handleMomoResult(ArgumentMatchers.anyMap()))
        .thenReturn(new PaymentResult(PaymentOutcome.FAILED, "ORD123"));

    mockMvc
        .perform(get("/api/payment/momo/redirect").param("resultCode", "1006"))
        .andExpect(status().isFound())
        .andExpect(
            header()
                .string(
                    "Location",
                    "http://localhost:5173/order-result?result=payment-failed&orderCode=ORD123"));
  }

  // Chữ ký sai -> không cập nhật gì, báo kết quả không hợp lệ
  @Test
  void redirect_invalidSignature_shouldGoToInvalidPage() throws Exception {
    Mockito.when(orderService.handleMomoResult(ArgumentMatchers.anyMap()))
        .thenThrow(new IllegalArgumentException("Chữ ký kết quả thanh toán không hợp lệ"));

    mockMvc
        .perform(get("/api/payment/momo/redirect").param("resultCode", "0"))
        .andExpect(status().isFound())
        .andExpect(
            header().string("Location", "http://localhost:5173/order-result?result=invalid"));
  }

  // IPN: MoMo gọi thẳng server (JSON) -> xử lý, trả 204
  @Test
  void ipn_shouldHandleResultAndReturnNoContent() throws Exception {
    Mockito.when(orderService.handleMomoResult(ArgumentMatchers.anyMap()))
        .thenReturn(new PaymentResult(PaymentOutcome.PAID, "ORD123"));

    mockMvc
        .perform(
            post("/api/payment/momo/ipn")
                .with(csrf())
                .contentType(MediaType.APPLICATION_JSON)
                .content(
                    "{\"orderId\":\"ORD123_1\",\"resultCode\":0,\"amount\":150000,"
                        + "\"transId\":4088878653,\"signature\":\"abc\"}"))
        .andExpect(status().isNoContent());

    Mockito.verify(orderService)
        .handleMomoResult(
            ArgumentMatchers.argThat(
                (Map<String, String> p) ->
                    "0".equals(p.get("resultCode"))
                        && "150000".equals(p.get("amount"))
                        && "4088878653".equals(p.get("transId"))));
  }

  // Trang giả lập: bấm "Thanh toán" -> kết quả có chữ ký đi qua đúng hàm xử lý như MoMo thật
  @Test
  void simulator_pay_shouldReturnRedirectUrl() throws Exception {
    Map<String, String> signed = Map.of("orderId", "ORD123_1", "resultCode", "0");
    Mockito.when(momoService.simulateResult("ORD123", 150000L, true)).thenReturn(signed);
    Mockito.when(orderService.handleMomoResult(signed))
        .thenReturn(new PaymentResult(PaymentOutcome.PAID, "ORD123"));

    mockMvc
        .perform(
            post("/api/payment/momo/simulator/{orderCode}", "ORD123")
                .with(csrf())
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"result\":\"success\"}"))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.outcome").value("PAID"))
        .andExpect(
            jsonPath("$.redirectUrl").value("/order-result?result=successful&orderCode=ORD123"));
  }

  @Test
  void simulator_info_shouldShowAmountAndDeadline() throws Exception {
    mockMvc
        .perform(get("/api/payment/momo/simulator/{orderCode}", "ORD123"))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.amount").value(150000))
        .andExpect(jsonPath("$.status").value(-1));
  }

  // Chạy với MoMo thật (sandbox) thì tắt trang giả lập
  @Test
  void simulator_disabledInSandboxMode() throws Exception {
    Mockito.when(momoService.isSimulator()).thenReturn(false);

    mockMvc
        .perform(
            post("/api/payment/momo/simulator/{orderCode}", "ORD123")
                .with(csrf())
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"result\":\"success\"}"))
        .andExpect(status().isConflict());
    Mockito.verify(orderService, Mockito.never()).handleMomoResult(ArgumentMatchers.anyMap());
  }
}
