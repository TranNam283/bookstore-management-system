package com.bookstore.backend.dto;

import com.fasterxml.jackson.annotation.JsonProperty;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

/**
 * Chương trình khuyến mãi: thông tin chung, số phần (giảm theo sản phẩm / theo hóa đơn / voucher)
 * và hiệu quả bán hàng.
 */
@Data
@NoArgsConstructor
@AllArgsConstructor
@Builder(toBuilder = true)
public class PromotionProgramDTO {
  private String id;
  private String code;
  private String name;
  private String description;
  private LocalDateTime startAt;
  private LocalDateTime endAt;
  private Integer status; // 1 bật, 0 tạm dừng
  private String state; // RUNNING | UPCOMING | ENDED | PAUSED
  private String createdByName;
  private LocalDateTime createdAt;

  // 3 phần của chương trình
  private int productRuleCount; // số quy tắc giảm theo sản phẩm
  private int orderRuleCount; // số mức giảm theo hóa đơn
  private int voucherCount; // số voucher

  // hiệu quả: đơn đã bán có áp dụng chương trình, tổng tiền đã giảm, doanh thu các đơn đó
  private long orderCount;
  private double discountTotal;
  private double revenue;

  // chỉ gửi lên khi tạo chương trình: tạo luôn các phần (giảm theo sản phẩm / theo hóa đơn,
  // voucher)
  @Builder.Default
  @JsonProperty(access = JsonProperty.Access.WRITE_ONLY)
  private List<PromotionDTO> rules = new ArrayList<>();

  @Builder.Default
  @JsonProperty(access = JsonProperty.Access.WRITE_ONLY)
  private List<VoucherDTO> vouchers = new ArrayList<>();
}
