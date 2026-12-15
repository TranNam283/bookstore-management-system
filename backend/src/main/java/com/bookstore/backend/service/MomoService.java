package com.bookstore.backend.service;

import com.bookstore.backend.dto.MomoRequest;
import com.bookstore.backend.dto.MomoResponse;
import com.bookstore.backend.dto.OrderDTO;
import com.bookstore.backend.utils.HmacUtils;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ThreadLocalRandom;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.client.SimpleClientHttpRequestFactory;
import org.springframework.stereotype.Service;
import org.springframework.web.client.RestTemplate;

/**
 * Cổng thanh toán MoMo (bên thứ 3). Lớp này chỉ làm việc với MoMo: tạo yêu cầu thanh toán, kiểm tra
 * chữ ký kết quả, hoàn tiền. Việc cập nhật hóa đơn nằm ở {@link OrderService#handleMomoResult}.
 *
 * <p>Hai chế độ ({@code momo.mode}):
 *
 * <ul>
 *   <li>{@code simulator} (mặc định khi chạy local): mã QR của môi trường thử nghiệm MoMo chỉ quét
 *       được bằng app MoMo bản thử nghiệm, và MoMo không gọi IPN về được {@code localhost}, nên đơn
 *       sẽ đứng mãi ở "Chờ thanh toán". Ở chế độ này khách được chuyển tới trang thanh toán giả
 *       lập; trang đó đóng vai MoMo, tạo kết quả có chữ ký HMAC hợp lệ và đi qua đúng hàm xử lý kết
 *       quả như MoMo thật.
 *   <li>{@code sandbox}: gọi môi trường thử nghiệm thật của MoMo (test-payment.momo.vn).
 * </ul>
 */
@Service
public class MomoService {

  public static final String MODE_SIMULATOR = "simulator";
  public static final String MODE_SANDBOX = "sandbox";

  // mã lỗi MoMo dùng khi giả lập: 0 thành công, 1006 khách từ chối / hủy giao dịch
  public static final String RESULT_SUCCESS = "0";
  public static final String RESULT_USER_DECLINED = "1006";

  @Value("${momo.partnercode}")
  private String partnerCode;

  @Value("${momo.accesskey}")
  private String accessKey;

  @Value("${momo.secretkey}")
  private String secretKey;

  @Value("${momo.url}")
  private String momoUrl;

  @Value("${momo.redirect-url}")
  private String redirectUrl;

  @Value("${momo.ipn-url}")
  private String ipnUrl;

  @Value("${momo.refund-url}")
  private String refundUrl;

  @Value("${momo.mode:simulator}")
  private String mode = MODE_SIMULATOR;

  @Value("${frontend.url:http://localhost:5173}")
  private String frontendUrl = "http://localhost:5173";

  private final RestTemplate restTemplate;

  public MomoService() {
    SimpleClientHttpRequestFactory factory = new SimpleClientHttpRequestFactory();
    factory.setConnectTimeout(10_000);
    factory.setReadTimeout(15_000);
    this.restTemplate = new RestTemplate(factory);
  }

  public boolean isSimulator() {
    return !MODE_SANDBOX.equalsIgnoreCase(mode);
  }

  public String getMode() {
    return isSimulator() ? MODE_SIMULATOR : MODE_SANDBOX;
  }

  /** Mã đơn của cửa hàng từ orderId gửi MoMo ("ABC123_1734000000000" -> "ABC123"). */
  public static String orderCodeOf(String momoOrderId) {
    if (momoOrderId == null) {
      return null;
    }
    int cut = momoOrderId.indexOf('_');
    return cut < 0 ? momoOrderId : momoOrderId.substring(0, cut);
  }

  /**
   * Tạo yêu cầu thanh toán, trả về payUrl để chuyển khách sang trang thanh toán. Mỗi lần thanh toán
   * dùng một orderId riêng (mã đơn + thời điểm) vì MoMo không nhận lại orderId đã dùng, nhờ đó
   * khách thanh toán lại được khi lần trước thất bại.
   */
  public MomoResponse createPayment(OrderDTO order) {
    String orderId = order.getOrderCode() + "_" + System.currentTimeMillis();
    long amount = Math.round(order.getTotal() == null ? 0 : order.getTotal());

    if (isSimulator()) {
      String payUrl =
          frontendUrl
              + "/payment/momo-simulator?orderCode="
              + encode(order.getOrderCode())
              + "&orderId="
              + encode(orderId);
      return MomoResponse.builder()
          .payUrl(payUrl)
          .orderId(orderId)
          .resultCode(0)
          .message("Cổng thanh toán giả lập (môi trường phát triển)")
          .build();
    }

    String requestId = UUID.randomUUID().toString();
    String orderInfo = "Thanh toan don hang " + order.getOrderCode();
    String extraData = "";
    String rawSignature =
        "accessKey="
            + accessKey
            + "&amount="
            + amount
            + "&extraData="
            + extraData
            + "&ipnUrl="
            + ipnUrl
            + "&orderId="
            + orderId
            + "&orderInfo="
            + orderInfo
            + "&partnerCode="
            + partnerCode
            + "&redirectUrl="
            + redirectUrl
            + "&requestId="
            + requestId
            + "&requestType=captureWallet";

    MomoRequest request =
        MomoRequest.builder()
            .partnerCode(partnerCode)
            .accessKey(accessKey)
            .requestId(requestId)
            .amount(String.valueOf(amount))
            .orderId(orderId)
            .orderInfo(orderInfo)
            .redirectUrl(redirectUrl)
            .ipnUrl(ipnUrl)
            .extraData(extraData)
            .requestType("captureWallet")
            .lang("vi")
            .signature(HmacUtils.hmacSha256Hex(rawSignature, secretKey))
            .build();

    MomoResponse response = restTemplate.postForObject(momoUrl, request, MomoResponse.class);
    if (response == null || response.getResultCode() != 0 || response.getPayUrl() == null) {
      throw new IllegalStateException(
          "MoMo không tạo được yêu cầu thanh toán"
              + (response != null && response.getMessage() != null
                  ? ": " + response.getMessage()
                  : ""));
    }
    return response;
  }

  /**
   * Chuỗi ký của kết quả thanh toán (IPN và redirect) theo MoMo v2: các khóa xếp theo a-z. Đối
   * chiếu mã mẫu chính thức github.com/momo-wallet/payment (php/PayMoMo/ipn_momo.php).
   */
  private String resultRawSignature(Map<String, String> p) {
    return "accessKey="
        + accessKey
        + "&amount="
        + value(p, "amount")
        + "&extraData="
        + value(p, "extraData")
        + "&message="
        + value(p, "message")
        + "&orderId="
        + value(p, "orderId")
        + "&orderInfo="
        + value(p, "orderInfo")
        + "&orderType="
        + value(p, "orderType")
        + "&partnerCode="
        + value(p, "partnerCode")
        + "&payType="
        + value(p, "payType")
        + "&requestId="
        + value(p, "requestId")
        + "&responseTime="
        + value(p, "responseTime")
        + "&resultCode="
        + value(p, "resultCode")
        + "&transId="
        + value(p, "transId");
  }

  /** Kết quả thanh toán có đúng do MoMo ký (bằng khóa bí mật của cửa hàng) không. */
  public boolean verifySignature(Map<String, String> params) {
    if (params == null || params.get("signature") == null) {
      return false;
    }
    String expected = HmacUtils.hmacSha256Hex(resultRawSignature(params), secretKey);
    return HmacUtils.matches(expected, params.get("signature"));
  }

  /**
   * Trang thanh toán giả lập đóng vai MoMo: tạo kết quả thanh toán giống hệt MoMo gửi về (kèm chữ
   * ký). Kết quả này đi qua đúng hàm kiểm tra chữ ký + cập nhật hóa đơn như MoMo thật.
   */
  public Map<String, String> simulateResult(String orderCode, long amount, boolean success) {
    if (!isSimulator()) {
      throw new IllegalStateException(
          "Chỉ dùng cổng thanh toán giả lập ở chế độ momo.mode=simulator");
    }
    Map<String, String> p = new LinkedHashMap<>();
    p.put("partnerCode", partnerCode);
    p.put("orderId", orderCode + "_" + System.currentTimeMillis());
    p.put("requestId", UUID.randomUUID().toString());
    p.put("amount", String.valueOf(amount));
    p.put("orderInfo", "Thanh toan don hang " + orderCode);
    p.put("orderType", "momo_wallet");
    p.put(
        "transId",
        success
            ? String.valueOf(ThreadLocalRandom.current().nextLong(1_000_000_000L, 9_999_999_999L))
            : "0");
    p.put("resultCode", success ? RESULT_SUCCESS : RESULT_USER_DECLINED);
    p.put("message", success ? "Thanh toán thành công." : "Giao dịch bị từ chối bởi người dùng.");
    p.put("payType", "qr");
    p.put("responseTime", String.valueOf(System.currentTimeMillis()));
    p.put("extraData", "");
    p.put("signature", HmacUtils.hmacSha256Hex(resultRawSignature(p), secretKey));
    return p;
  }

  /**
   * Hoàn tiền một giao dịch MoMo. Chế độ giả lập: không gọi MoMo, trả về mã hoàn tiền giả lập.
   *
   * @return mã giao dịch hoàn tiền
   */
  public String refund(String orderCode, String transId, double amount, String description) {
    if (isSimulator()) {
      return "SIM-REFUND-" + System.currentTimeMillis();
    }
    String refundOrderId = orderCode + "_REFUND_" + System.currentTimeMillis();
    String requestId = UUID.randomUUID().toString();
    String amountText = String.valueOf(Math.round(amount));
    String desc = description == null ? "Hoan tien don hang " + orderCode : description;
    String rawSignature =
        "accessKey="
            + accessKey
            + "&amount="
            + amountText
            + "&description="
            + desc
            + "&orderId="
            + refundOrderId
            + "&partnerCode="
            + partnerCode
            + "&requestId="
            + requestId
            + "&transId="
            + transId;

    Map<String, Object> body = new LinkedHashMap<>();
    body.put("partnerCode", partnerCode);
    body.put("accessKey", accessKey);
    body.put("requestId", requestId);
    body.put("amount", amountText);
    body.put("orderId", refundOrderId);
    body.put("transId", transId);
    body.put("lang", "vi");
    body.put("description", desc);
    body.put("signature", HmacUtils.hmacSha256Hex(rawSignature, secretKey));

    @SuppressWarnings("unchecked")
    Map<String, Object> response = restTemplate.postForObject(refundUrl, body, Map.class);
    if (response == null || !"0".equals(String.valueOf(response.get("resultCode")))) {
      throw new IllegalStateException(
          "Hoàn tiền MoMo thất bại" + (response != null ? ": " + response.get("message") : ""));
    }
    return refundOrderId;
  }

  private static String value(Map<String, String> p, String key) {
    String v = p.get(key);
    return v == null ? "" : v;
  }

  private static String encode(String value) {
    return URLEncoder.encode(value, StandardCharsets.UTF_8);
  }
}
