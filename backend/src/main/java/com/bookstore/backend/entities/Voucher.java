package com.bookstore.backend.entities;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.FetchType;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;
import java.time.LocalDateTime;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

/**
 * Voucher - mã giảm giá khách nhập khi thanh toán, giảm trên cả hóa đơn. Có giá trị đơn tối thiểu,
 * giới hạn tổng lượt dùng và số lần mỗi khách được dùng. Thuộc một {@link PromotionProgram chương
 * trình khuyến mãi}: dùng được khi chương trình đang chạy.
 */
@Entity
@Table(name = "voucher")
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class Voucher {

  @Id
  @GeneratedValue(strategy = GenerationType.UUID)
  private String id;

  @Column(nullable = false, unique = true, length = 30)
  private String code;

  @Column(nullable = false, length = 150)
  private String name;

  @Column(length = 500)
  private String description;

  @Column(nullable = false, length = 10)
  private String discountType; // PERCENT | FIXED

  @Column(nullable = false)
  private Double discountValue;

  private Double maxDiscount; // giảm tối đa khi giảm theo %

  @Builder.Default
  @Column(nullable = false)
  private Double minOrderValue = 0.0; // giá trị đơn tối thiểu

  @Column(nullable = false)
  private Integer usageLimit; // tổng lượt dùng tối đa

  @Builder.Default
  @Column(nullable = false)
  private Integer usedCount = 0; // số lượt đã dùng

  @Builder.Default
  @Column(nullable = false)
  private Integer perUserLimit = 1; // số lần mỗi khách được dùng

  // chương trình chứa voucher (thời gian, trạng thái lấy theo chương trình)
  @ManyToOne(optional = false)
  @JoinColumn(name = "program_id", nullable = false)
  private PromotionProgram program;

  @ManyToOne(fetch = FetchType.LAZY)
  @JoinColumn(name = "created_by")
  private User createdBy;

  @Builder.Default
  @Column(nullable = false)
  private LocalDateTime createdAt = LocalDateTime.now();
}
