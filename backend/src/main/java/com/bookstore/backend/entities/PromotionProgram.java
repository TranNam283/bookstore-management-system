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
 * Chương trình khuyến mãi: mã, tên, thời gian và trạng thái. Một chương trình gồm 3 phần:
 *
 * <ul>
 *   <li>giảm theo sản phẩm: các {@link Promotion} phạm vi ALL / CATEGORY / BOOK (giảm / cuốn);
 *   <li>giảm theo hóa đơn: các {@link Promotion} phạm vi ORDER (đơn đạt mức tối thiểu thì giảm);
 *   <li>voucher: các {@link Voucher} khách nhập mã khi thanh toán.
 * </ul>
 *
 * <p>Các phần chỉ có hiệu lực khi chương trình đang bật và trong thời gian chương trình.
 */
@Entity
@Table(name = "promotion_program")
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class PromotionProgram {

  @Id
  @GeneratedValue(strategy = GenerationType.UUID)
  private String id;

  @Column(nullable = false, unique = true, length = 30)
  private String code;

  @Column(nullable = false, length = 150)
  private String name;

  @Column(length = 500)
  private String description;

  @Column(nullable = false)
  private LocalDateTime startAt;

  @Column(nullable = false)
  private LocalDateTime endAt;

  @Builder.Default
  @Column(nullable = false)
  private Integer status = 1; // 1 bật, 0 tạm dừng

  @ManyToOne(fetch = FetchType.LAZY)
  @JoinColumn(name = "created_by")
  private User createdBy;

  @Builder.Default
  @Column(nullable = false)
  private LocalDateTime createdAt = LocalDateTime.now();
}
