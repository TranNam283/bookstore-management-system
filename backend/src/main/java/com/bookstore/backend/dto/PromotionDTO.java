package com.bookstore.backend.dto;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

/**
 * Quy tắc giảm giá của chương trình khuyến mãi (theo sản phẩm hoặc theo hóa đơn), kèm thời gian /
 * trạng thái của chương trình và hiệu quả bán hàng.
 */
@Data
@NoArgsConstructor
@AllArgsConstructor
@Builder(toBuilder = true)
public class PromotionDTO {
  private String id;
  private String programId; // chương trình chứa quy tắc
  private String programCode;
  private String programName;
  private String label; // mô tả ngắn, ví dụ "Đơn từ 300.000đ giảm 20.000đ"
  private String discountType; // PERCENT | FIXED
  private Double discountValue;
  private Double maxDiscount;
  private Double minOrderValue; // giá trị đơn tối thiểu (khuyến mãi theo hóa đơn)
  private String scope; // ALL | CATEGORY | BOOK (theo sản phẩm) | ORDER (theo hóa đơn)
  // thời gian, trạng thái của chương trình (chỉ đọc)
  private LocalDateTime startAt;
  private LocalDateTime endAt;
  private Integer status; // 1 bật, 0 tạm dừng
  private String state; // RUNNING | UPCOMING | ENDED | PAUSED

  @Builder.Default private List<String> categoryIds = new ArrayList<>();
  @Builder.Default private List<String> categoryNames = new ArrayList<>();
  @Builder.Default private List<String> bookIds = new ArrayList<>();
  @Builder.Default private List<String> bookTitles = new ArrayList<>();

  private String createdByName;
  private LocalDateTime createdAt;
}
