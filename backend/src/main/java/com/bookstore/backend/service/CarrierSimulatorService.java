package com.bookstore.backend.service;

import com.bookstore.backend.dto.ShipmentDTO;
import com.bookstore.backend.dto.ShippingWebhookRequest;
import com.bookstore.backend.entities.Shipment;
import com.bookstore.backend.repository.ShipmentRepository;
import com.bookstore.backend.utils.ShipmentMapper;
import jakarta.persistence.EntityNotFoundException;
import java.time.LocalDateTime;
import java.time.temporal.ChronoUnit;
import java.util.List;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Giả lập phía đơn vị vận chuyển (nhóm không làm shipper): trang "Cổng đơn vị vận chuyển" dùng
 * service này để xem vận đơn và báo trạng thái. Mỗi lần báo, service ký dữ liệu bằng khóa bí mật
 * chung rồi gửi vào đúng hàm xử lý webhook của cửa hàng - giống hệt ĐVVC thật gọi {@code POST
 * /api/shipping/webhook}.
 */
@Service
public class CarrierSimulatorService {

  @Value("${app.shipping.simulator.enabled:true}")
  private boolean enabled = true;

  private final ShipmentRepository shipmentRepository;
  private final ShippingService shippingService;

  public CarrierSimulatorService(
      ShipmentRepository shipmentRepository, ShippingService shippingService) {
    this.shipmentRepository = shipmentRepository;
    this.shippingService = shippingService;
  }

  private void requireEnabled() {
    if (!enabled) {
      throw new IllegalStateException("Trang giả lập đơn vị vận chuyển đang tắt");
    }
  }

  @Transactional(readOnly = true)
  public List<ShipmentDTO> getShipments(String status) {
    requireEnabled();
    List<Shipment> shipments =
        status == null || status.isBlank()
            ? shipmentRepository.findAllByOrderByCreatedAtDesc()
            : shipmentRepository.findByStatusOrderByCreatedAtDesc(status);
    return shipments.stream().map(s -> ShipmentMapper.toDTO(s, true)).toList();
  }

  /** ĐVVC báo một trạng thái vận đơn (lấy hàng / đang giao / giao thành công / thất bại). */
  @Transactional
  public ShipmentDTO pushEvent(String trackingCode, String status, String note, String location) {
    requireEnabled();
    ShippingWebhookRequest request =
        shippingService.sign(
            ShippingWebhookRequest.builder()
                .trackingCode(trackingCode)
                .status(status)
                .note(note)
                .location(location)
                .time(LocalDateTime.now().truncatedTo(ChronoUnit.SECONDS).toString())
                .build());
    shippingService.handleWebhook(request);
    Shipment shipment =
        shipmentRepository
            .findByTrackingCode(trackingCode)
            .orElseThrow(() -> new EntityNotFoundException("Không tìm thấy vận đơn"));
    return ShipmentMapper.toDTO(shipment, true);
  }
}
