package com.bookstore.backend.dto;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

/**
 * Dữ liệu đơn vị vận chuyển gửi về (webhook) khi trạng thái vận đơn thay đổi. {@code signature} =
 * HMAC-SHA256 của chuỗi "location=..&note=..&status=..&time=..&trackingCode=.." bằng khóa bí mật
 * chung giữa cửa hàng và đơn vị vận chuyển.
 */
@Data
@NoArgsConstructor
@AllArgsConstructor
@Builder(toBuilder = true)
public class ShippingWebhookRequest {
  private String trackingCode;
  private String status;
  private String note;
  private String location;
  private String time; // ISO-8601, giờ Việt Nam
  private String signature;
}
