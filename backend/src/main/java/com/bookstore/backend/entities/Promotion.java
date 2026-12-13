package com.bookstore.backend.entities;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.FetchType;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.JoinTable;
import jakarta.persistence.ManyToMany;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

/**
 * Chương trình khuyến mãi trong một khoảng thời gian, giảm theo % (có mức trần) hoặc số tiền:
 *
 * <ul>
 *   <li>theo sản phẩm: giảm / cuốn cho mọi sách (ALL), theo thể loại (CATEGORY) hoặc sách chỉ định
 *       (BOOK);
 *   <li>theo hóa đơn (ORDER): giảm trên cả hóa đơn khi giá trị đơn đạt {@code minOrderValue}.
 * </ul>
 */
@Entity
@Table(name = "promotion")
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class Promotion {

  public static final String PERCENT = "PERCENT";
  public static final String FIXED = "FIXED";
  public static final String SCOPE_ALL = "ALL";
  public static final String SCOPE_CATEGORY = "CATEGORY";
  public static final String SCOPE_BOOK = "BOOK";
  public static final String SCOPE_ORDER = "ORDER";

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

  private Double maxDiscount; // mức giảm tối đa (/ cuốn hoặc / hóa đơn) khi giảm theo %

  // giá trị đơn tối thiểu để được giảm (chỉ dùng cho khuyến mãi theo hóa đơn)
  @Builder.Default
  @Column(nullable = false)
  private Double minOrderValue = 0.0;

  @Builder.Default
  @Column(nullable = false, length = 10)
  private String scope = SCOPE_ALL;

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

  // thể loại được áp dụng (scope = CATEGORY) - quan hệ n-n qua bảng promotion_category
  @Builder.Default
  @ManyToMany
  @JoinTable(
      name = "promotion_category",
      joinColumns = @JoinColumn(name = "promotion_id"),
      inverseJoinColumns = @JoinColumn(name = "category_id"))
  private List<Category> categories = new ArrayList<>();

  // sách được áp dụng (scope = BOOK) - quan hệ n-n qua bảng promotion_book
  @Builder.Default
  @ManyToMany
  @JoinTable(
      name = "promotion_book",
      joinColumns = @JoinColumn(name = "promotion_id"),
      inverseJoinColumns = @JoinColumn(name = "book_id"))
  private List<Book> books = new ArrayList<>();
}
