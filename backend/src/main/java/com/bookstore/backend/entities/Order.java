package com.bookstore.backend.entities;

import jakarta.persistence.CascadeType;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.FetchType;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.OneToMany;
import jakarta.persistence.OneToOne;
import jakarta.persistence.OrderBy;
import jakarta.persistence.Table;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

@Entity
@Table(name = "orders")
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class Order {

  @Id
  @GeneratedValue(strategy = GenerationType.UUID)
  private String id;

  @Column(nullable = false, unique = true, length = 15)
  private String orderCode;

  @Column(nullable = false, length = 50)
  private String fullname;

  @Column(nullable = false, length = 15)
  private String phone;

  @Column(nullable = false, length = 70)
  private String speaddress;

  @Column(nullable = false, length = 70)
  private String city;

  @Column(nullable = false, length = 70)
  private String ward;

  @Column(nullable = false, length = 15)
  private String paymethod;

  @Column(nullable = false)
  private Integer status;

  @Column(nullable = false)
  private Double
      total; // tổng thanh toán = subtotal - discountTotal - orderDiscount - voucherDiscount

  // Tổng tiền trước giảm giá
  @Builder.Default
  @Column(nullable = false)
  private Double subtotal = 0.0;

  // Tổng tiền giảm giá
  @Builder.Default
  @Column(nullable = false)
  private Double discountTotal = 0.0;

  // Nhân viên xác nhận đơn (dùng cho thống kê theo nhân viên)
  @ManyToOne(fetch = FetchType.LAZY)
  @JoinColumn(name = "staffId")
  private User staff;

  private LocalDateTime confirmedAt;

  // Khuyến mãi theo hóa đơn (tự áp dụng khi giá trị đơn đạt mức tối thiểu)
  @ManyToOne(fetch = FetchType.LAZY)
  @JoinColumn(name = "orderPromotionId")
  private Promotion orderPromotion;

  // Tiền giảm theo khuyến mãi hóa đơn
  @Builder.Default
  @Column(nullable = false)
  private Double orderDiscount = 0.0;

  // Voucher (mã giảm giá) áp dụng cho cả hóa đơn
  @ManyToOne(fetch = FetchType.LAZY)
  @JoinColumn(name = "voucherId")
  private Voucher voucher;

  @Column(length = 30)
  private String voucherCode;

  // Tiền giảm bằng voucher
  @Builder.Default
  @Column(nullable = false)
  private Double voucherDiscount = 0.0;

  @Builder.Default
  @Column(nullable = false)
  private LocalDateTime createdAt = LocalDateTime.now();

  @ManyToOne
  @JoinColumn(name = "userId", nullable = false)
  private User user;

  @OneToMany(mappedBy = "order", cascade = CascadeType.ALL, fetch = FetchType.LAZY)
  private List<OrderDetail> items;

  @OneToMany(mappedBy = "order", cascade = CascadeType.ALL, fetch = FetchType.LAZY)
  private List<Payment> payments;

  // Lịch sử chuyển trạng thái
  @Builder.Default
  @OneToMany(mappedBy = "order", cascade = CascadeType.ALL, fetch = FetchType.LAZY)
  @OrderBy("createdAt ASC")
  private List<OrderStatusHistory> history = new ArrayList<>();

  // Phiếu xuất kho bán hàng (tạo khi đơn vị vận chuyển lấy hàng -> Đang giao)
  @OneToOne(mappedBy = "order", fetch = FetchType.LAZY)
  private ExportReceipt exportReceipt;

  // Vận đơn giao cho đơn vị vận chuyển (tạo khi nhân viên bàn giao đơn đã xác nhận)
  @OneToOne(mappedBy = "order", fetch = FetchType.LAZY)
  private Shipment shipment;

  // Hủy đơn: lý do và ai hủy (CUSTOMER / STAFF / PAYMENT / SYSTEM)
  @Column(length = 255)
  private String cancelReason;

  @Column(length = 20)
  private String cancelledBy;

  // Thời điểm giao thành công (mốc tính hạn yêu cầu trả hàng)
  private LocalDateTime deliveredAt;

  // Yêu cầu trả hàng của khách: REQUESTED (chờ duyệt) / APPROVED / REJECTED
  @Column(length = 20)
  private String returnStatus;

  @Column(length = 255)
  private String returnReason;

  private LocalDateTime returnRequestedAt;

  /** Ghi một dòng lịch sử trạng thái. */
  public void addHistory(Integer from, Integer to, User staff, String note) {
    addHistory(from, to, staff, note, staff != null ? "STAFF" : null);
  }

  /** Ghi một dòng lịch sử trạng thái kèm người thực hiện (khách, nhân viên, ĐVVC, ...). */
  public void addHistory(Integer from, Integer to, User staff, String note, String actor) {
    if (history == null) {
      history = new ArrayList<>();
    }
    history.add(
        OrderStatusHistory.builder()
            .order(this)
            .fromStatus(from)
            .toStatus(to)
            .staff(staff)
            .actor(actor)
            .note(note)
            .createdAt(LocalDateTime.now())
            .build());
  }

  /** Tính lại các tổng tiền của hóa đơn từ các dòng chi tiết. */
  public void recalculateTotals() {
    double sub = 0;
    double disc = 0;
    if (items != null) {
      for (OrderDetail item : items) {
        item.calculateAmounts();
        sub += item.getSubtotal();
        disc += item.getDiscountAmount();
      }
    }
    double orderDisc = orderDiscount == null ? 0 : orderDiscount;
    double voucher = voucherDiscount == null ? 0 : voucherDiscount;
    this.subtotal = sub;
    this.discountTotal = disc;
    this.total = Math.max(0, sub - disc - orderDisc - voucher);
  }
}
