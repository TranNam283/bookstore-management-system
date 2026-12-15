package com.bookstore.backend.dto;

import java.time.LocalDateTime;
import java.util.List;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

/** Vận đơn (kèm thông tin người nhận để trang giả lập đơn vị vận chuyển hiển thị). */
@Data
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class ShipmentDTO {
  private String carrier;
  private String trackingCode;
  private String status;
  private String statusLabel;
  private Double codAmount;
  private String createdByName;
  private LocalDateTime createdAt;
  private LocalDateTime pickedUpAt;
  private LocalDateTime deliveredAt;
  private List<String> nextStatuses; // trạng thái ĐVVC được báo tiếp
  private List<ShipmentEventDTO> events;

  // thông tin đơn hàng (cho trang đơn vị vận chuyển)
  private String orderCode;
  private Integer orderStatus;
  private String receiverName;
  private String receiverPhone;
  private String address;
  private String paymethod;
  private Integer totalQuantity;
}
