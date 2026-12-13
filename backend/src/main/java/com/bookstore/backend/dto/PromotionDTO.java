package com.bookstore.backend.dto;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

/** Chương trình khuyến mãi (kèm trạng thái theo thời điểm hiện tại và hiệu quả bán hàng). */
@Data
@NoArgsConstructor
@AllArgsConstructor
@Builder(toBuilder = true)
public class PromotionDTO {
  private String id;
  private String code;
  private String name;
  private String description;
  private String discountType; // PERCENT | FIXED
  private Double discountValue;
  private Double maxDiscount;
  private Double minOrderValue; // giá trị đơn tối thiểu (khuyến mãi theo hóa đơn)
  private String scope; // ALL | CATEGORY | BOOK (theo sản phẩm) | ORDER (theo hóa đơn)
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

  // hiệu quả: tính từ các hóa đơn đã bán có dòng hàng áp chương trình này
  private long orderCount;
  private long quantity;
  private double discountTotal;
  private double revenue;
}
