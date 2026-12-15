package com.bookstore.backend.utils;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import org.apache.commons.codec.binary.Hex;

/**
 * Chữ ký HMAC-SHA256 dùng chung cho cổng thanh toán (MoMo) và đơn vị vận chuyển (webhook): bên gửi
 * ký chuỗi dữ liệu bằng khóa bí mật chung, bên nhận ký lại và so sánh. Ai không có khóa bí mật thì
 * không giả mạo được kết quả thanh toán / trạng thái giao hàng.
 */
public final class HmacUtils {

  private HmacUtils() {}

  public static String hmacSha256Hex(String data, String key) {
    try {
      Mac mac = Mac.getInstance("HmacSHA256");
      mac.init(new SecretKeySpec(key.getBytes(StandardCharsets.UTF_8), "HmacSHA256"));
      return Hex.encodeHexString(mac.doFinal(data.getBytes(StandardCharsets.UTF_8)));
    } catch (Exception e) {
      throw new IllegalStateException("Không tạo được chữ ký HMAC-SHA256", e);
    }
  }

  /** So sánh chữ ký trong thời gian cố định (không lộ thông tin qua thời gian so sánh). */
  public static boolean matches(String expected, String actual) {
    if (expected == null || actual == null) {
      return false;
    }
    return MessageDigest.isEqual(
        expected.getBytes(StandardCharsets.UTF_8), actual.getBytes(StandardCharsets.UTF_8));
  }
}
