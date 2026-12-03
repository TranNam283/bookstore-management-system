package com.bookstore.backend.dto;

import java.time.LocalDateTime;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

/** Một lần dùng voucher: hóa đơn, khách hàng, số tiền giảm. */
@Data
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class VoucherUsageDTO {
  private String id;
  private String voucherId;
  private String voucherCode;
  private String orderId;
  private String orderCode;
  private Integer orderStatus;
  private Double orderTotal;
  private String userId;
  private String customerName;
  private String customerEmail;
  private Double discountAmount;
  private LocalDateTime usedAt;
}
