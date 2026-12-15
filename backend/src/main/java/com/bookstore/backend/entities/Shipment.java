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
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

/**
 * Vận đơn: cửa hàng giao đơn cho đơn vị vận chuyển (bên thứ 3) và nhận lại mã vận đơn. Trạng thái
 * vận đơn do đơn vị vận chuyển báo về (webhook); mỗi lần báo là một dòng hành trình.
 */
@Entity
@Table(name = "shipment")
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class Shipment {

  public static final String READY_TO_PICK = "READY_TO_PICK"; // chờ lấy hàng
  public static final String PICKED_UP = "PICKED_UP"; // đã lấy hàng
  public static final String DELIVERING = "DELIVERING"; // đang giao (cập nhật hành trình)
  public static final String DELIVERED = "DELIVERED"; // giao thành công
  public static final String FAILED = "FAILED"; // giao thất bại, hoàn hàng về shop
  public static final String CANCELLED = "CANCELLED"; // shop hủy trước khi lấy hàng

  /** Trạng thái vận đơn được chuyển tới từ trạng thái hiện tại. */
  public static final Map<String, Set<String>> NEXT =
      Map.of(
          READY_TO_PICK, Set.of(PICKED_UP, CANCELLED),
          PICKED_UP, Set.of(DELIVERING, DELIVERED, FAILED),
          DELIVERING, Set.of(DELIVERING, DELIVERED, FAILED));

  public static final Map<String, String> LABELS =
      Map.of(
          READY_TO_PICK, "Chờ lấy hàng",
          PICKED_UP, "Đã lấy hàng",
          DELIVERING, "Đang giao",
          DELIVERED, "Giao thành công",
          FAILED, "Giao thất bại",
          CANCELLED, "Đã hủy vận đơn");

  @Id
  @GeneratedValue(strategy = GenerationType.UUID)
  private String id;

  @OneToOne(fetch = FetchType.LAZY)
  @JoinColumn(name = "orderId", nullable = false, unique = true)
  private Order order;

  @Column(nullable = false, length = 60)
  private String carrier;

  @Column(nullable = false, unique = true, length = 30)
  private String trackingCode;

  @Column(nullable = false, length = 20)
  private String status;

  // tiền đơn vị vận chuyển thu hộ khi giao (đơn COD), 0 nếu khách đã thanh toán online
  @Builder.Default
  @Column(nullable = false)
  private Double codAmount = 0.0;

  // nhân viên tạo vận đơn (bàn giao hàng)
  @ManyToOne(fetch = FetchType.LAZY)
  @JoinColumn(name = "createdBy")
  private User createdBy;

  @Builder.Default
  @Column(nullable = false)
  private LocalDateTime createdAt = LocalDateTime.now();

  private LocalDateTime pickedUpAt;

  private LocalDateTime deliveredAt;

  @Builder.Default
  @OneToMany(mappedBy = "shipment", cascade = CascadeType.ALL, fetch = FetchType.LAZY)
  @OrderBy("createdAt ASC")
  private List<ShipmentEvent> events = new ArrayList<>();

  public void addEvent(String status, String description, String location, LocalDateTime time) {
    if (events == null) {
      events = new ArrayList<>();
    }
    LocalDateTime at = time == null ? LocalDateTime.now() : time;
    // Giờ ĐVVC gửi về chỉ chính xác tới giây: nếu không muộn hơn mốc trước (cùng một giây) thì đặt
    // sau mốc trước 1 micro giây, để hành trình luôn hiện đúng thứ tự trạng thái.
    if (!events.isEmpty()) {
      LocalDateTime last = events.get(events.size() - 1).getCreatedAt();
      if (last != null && !at.isAfter(last)) {
        at = last.plus(1, ChronoUnit.MICROS);
      }
    }
    events.add(
        ShipmentEvent.builder()
            .shipment(this)
            .status(status)
            .description(description)
            .location(location)
            .createdAt(at)
            .build());
  }

  public boolean canMoveTo(String next) {
    return NEXT.getOrDefault(status, Set.of()).contains(next);
  }
}
