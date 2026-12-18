package com.bookstore.backend.dto;

import java.time.LocalDateTime;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

/** Mã giảm giá (kèm trạng thái theo thời điểm hiện tại, số lượt đã dùng, tổng tiền đã giảm). */
@Data
@NoArgsConstructor
@AllArgsConstructor
@Builder(toBuilder = true)
public class VoucherDTO {
  private String id;
  private String programId; // chương trình chứa voucher
  private String programCode;
  private String programName;
  private String code;
  private String name;
  private String description;
  private String discountType; // PERCENT | FIXED
  private Double discountValue;
  private Double maxDiscount;
  private Double minOrderValue;
  private Integer usageLimit;
  private Integer usedCount;
  private Integer perUserLimit;
  // thời gian, trạng thái của chương trình (chỉ đọc)
  private LocalDateTime startAt;
  private LocalDateTime endAt;
  private Integer status; // 1 bật, 0 tạm dừng
  private String state; // RUNNING | UPCOMING | ENDED | PAUSED | SOLD_OUT
  private String createdByName;
  private LocalDateTime createdAt;

  private int remaining; // số lượt còn lại
  private double totalDiscount; // tổng tiền đã giảm cho khách
}
