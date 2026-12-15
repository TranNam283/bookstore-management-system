package com.bookstore.backend.dto;

import java.time.LocalDateTime;
import java.util.List;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

@Data
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class OrderDTO {
  private String id;
  private String orderCode;
  private String fullname;
  private String phone;
  private String speaddress;
  private String city;
  private String ward;
  private String paymethod;
  private Integer status;
  private Double total; // tổng thanh toán (sau giảm)
  private Double subtotal; // tổng tiền trước giảm
  private Double discountTotal; // tổng tiền giảm theo sản phẩm (khuyến mãi / giảm giá sách)
  private String orderPromotionId; // khuyến mãi theo hóa đơn được áp dụng
  private String orderPromotionName;
  private Double orderDiscount; // tiền giảm theo khuyến mãi hóa đơn
  private String voucherCode; // mã giảm giá khách nhập (gửi lên khi đặt hàng)
  private Double voucherDiscount; // tiền giảm bằng voucher
  private Integer totalQuantity; // tổng số cuốn
  private String staffId; // nhân viên xác nhận
  private String staffName;
  private LocalDateTime confirmedAt;
  private String accountEmail;
  private LocalDateTime createdAt;
  private List<OrderDetailDTO> items;
  private List<OrderStatusHistoryDTO> history; // lịch sử trạng thái
  private String exportReceiptCode; // phiếu xuất kho bán hàng
  private ShipmentDTO shipment; // vận đơn giao cho đơn vị vận chuyển
  private String cancelReason; // lý do hủy
  private String cancelledBy; // ai hủy: CUSTOMER / STAFF / PAYMENT / SYSTEM
  private LocalDateTime deliveredAt; // thời điểm giao thành công
  private String returnStatus; // yêu cầu trả hàng: REQUESTED / APPROVED / REJECTED
  private String returnReason;
  private LocalDateTime returnRequestedAt;
  private LocalDateTime paymentExpiresAt; // hạn thanh toán (đơn chờ thanh toán)
}
