package com.bookstore.backend.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.bookstore.backend.dto.MomoResponse;
import com.bookstore.backend.dto.OrderDTO;
import com.bookstore.backend.utils.HmacUtils;
import java.util.HashMap;
import java.util.Map;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.test.util.ReflectionTestUtils;

/** Chữ ký kết quả thanh toán theo MoMo v2 và cổng thanh toán giả lập. */
class MomoServiceTest {

  private MomoService momoService;

  @BeforeEach
  void setUp() {
    momoService = new MomoService();
    ReflectionTestUtils.setField(momoService, "partnerCode", "MOMO");
    ReflectionTestUtils.setField(momoService, "accessKey", "F8BBA842ECF85");
    ReflectionTestUtils.setField(momoService, "secretKey", "K951B6PE1waDMi640xX08PD3vg6EkVlz");
    ReflectionTestUtils.setField(momoService, "mode", "simulator");
    ReflectionTestUtils.setField(momoService, "frontendUrl", "http://localhost:5173");
  }

  @Test
  void orderCodeOf_shouldStripAttemptSuffix() {
    assertEquals("ABC123", MomoService.orderCodeOf("ABC123_1734000000000"));
    assertEquals("ABC123", MomoService.orderCodeOf("ABC123"));
  }

  // Kết quả do cổng giả lập ký phải qua được bước kiểm tra chữ ký như kết quả MoMo thật
  @Test
  void simulatedResult_shouldHaveValidSignature() {
    Map<String, String> result = momoService.simulateResult("ABC123", 150000, true);

    assertTrue(momoService.verifySignature(result));
    assertEquals("0", result.get("resultCode"));
    assertEquals("150000", result.get("amount"));
    assertEquals("ABC123", MomoService.orderCodeOf(result.get("orderId")));
  }

  // Sửa bất kỳ trường nào (số tiền, mã kết quả) -> chữ ký không còn đúng
  @Test
  void tamperedResult_shouldFailVerification() {
    Map<String, String> declined =
        new HashMap<>(momoService.simulateResult("ABC123", 150000, false));
    assertEquals(MomoService.RESULT_USER_DECLINED, declined.get("resultCode"));

    declined.put("resultCode", "0");
    assertFalse(momoService.verifySignature(declined));

    Map<String, String> paid = new HashMap<>(momoService.simulateResult("ABC123", 150000, true));
    paid.put("amount", "1000");
    assertFalse(momoService.verifySignature(paid));

    paid.remove("signature");
    assertFalse(momoService.verifySignature(paid));
  }

  // Chữ ký theo đúng thứ tự trường của MoMo v2 (mẫu ipn_momo.php của MoMo)
  @Test
  void signature_shouldFollowMomoV2FieldOrder() {
    Map<String, String> p = new HashMap<>();
    p.put("partnerCode", "MOMO");
    p.put("orderId", "ABC123_1");
    p.put("requestId", "req-1");
    p.put("amount", "150000");
    p.put("orderInfo", "Thanh toan don hang ABC123");
    p.put("orderType", "momo_wallet");
    p.put("transId", "4088878653");
    p.put("resultCode", "0");
    p.put("message", "Thành công.");
    p.put("payType", "qr");
    p.put("responseTime", "1734000000000");
    p.put("extraData", "");
    String raw =
        "accessKey=F8BBA842ECF85&amount=150000&extraData=&message=Thành công.&orderId=ABC123_1"
            + "&orderInfo=Thanh toan don hang ABC123&orderType=momo_wallet&partnerCode=MOMO"
            + "&payType=qr&requestId=req-1&responseTime=1734000000000&resultCode=0"
            + "&transId=4088878653";
    p.put("signature", HmacUtils.hmacSha256Hex(raw, "K951B6PE1waDMi640xX08PD3vg6EkVlz"));

    assertTrue(momoService.verifySignature(p));
  }

  // Chế độ giả lập: payUrl trỏ tới trang thanh toán giả lập của frontend
  @Test
  void createPayment_simulator_shouldPointToSimulatorPage() {
    MomoResponse response =
        momoService.createPayment(OrderDTO.builder().orderCode("ABC123").total(150000d).build());

    assertTrue(
        response
            .getPayUrl()
            .startsWith("http://localhost:5173/payment/momo-simulator?orderCode=ABC123&orderId="));
    assertEquals(0, response.getResultCode());
  }

  @Test
  void refund_simulator_shouldNotCallMomo() {
    assertTrue(momoService.refund("ABC123", "4088878653", 150000, "Hủy đơn").startsWith("SIM-"));
  }

  @Test
  void simulateResult_shouldBeDisabledInSandboxMode() {
    ReflectionTestUtils.setField(momoService, "mode", "sandbox");

    assertFalse(momoService.isSimulator());
    assertThrows(
        IllegalStateException.class, () -> momoService.simulateResult("ABC123", 1000, true));
  }
}
