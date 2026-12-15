package com.bookstore.backend.utils;

import com.bookstore.backend.dto.ShipmentDTO;
import com.bookstore.backend.dto.ShipmentEventDTO;
import com.bookstore.backend.entities.Order;
import com.bookstore.backend.entities.OrderDetail;
import com.bookstore.backend.entities.Shipment;
import java.util.List;
import java.util.Objects;
import java.util.stream.Collectors;
import java.util.stream.Stream;

/** Chuyển vận đơn sang DTO (dùng cho trang hóa đơn và trang giả lập đơn vị vận chuyển). */
public final class ShipmentMapper {

  // thứ tự nút trên trang đơn vị vận chuyển
  private static final List<String> CARRIER_ACTIONS =
      List.of(Shipment.PICKED_UP, Shipment.DELIVERING, Shipment.DELIVERED, Shipment.FAILED);

  private ShipmentMapper() {}

  public static ShipmentDTO toDTO(Shipment s, boolean withOrderInfo) {
    if (s == null) {
      return null;
    }
    ShipmentDTO.ShipmentDTOBuilder b =
        ShipmentDTO.builder()
            .carrier(s.getCarrier())
            .trackingCode(s.getTrackingCode())
            .status(s.getStatus())
            .statusLabel(Shipment.LABELS.getOrDefault(s.getStatus(), s.getStatus()))
            .codAmount(s.getCodAmount())
            .createdByName(s.getCreatedBy() != null ? s.getCreatedBy().getFullname() : null)
            .createdAt(s.getCreatedAt())
            .pickedUpAt(s.getPickedUpAt())
            .deliveredAt(s.getDeliveredAt())
            .nextStatuses(CARRIER_ACTIONS.stream().filter(s::canMoveTo).toList())
            .events(
                s.getEvents() == null
                    ? List.of()
                    : s.getEvents().stream()
                        .map(
                            e ->
                                ShipmentEventDTO.builder()
                                    .status(e.getStatus())
                                    .description(e.getDescription())
                                    .location(e.getLocation())
                                    .createdAt(e.getCreatedAt())
                                    .build())
                        .collect(Collectors.toList()));

    Order o = s.getOrder();
    if (withOrderInfo && o != null) {
      b.orderCode(o.getOrderCode())
          .orderStatus(o.getStatus())
          .receiverName(o.getFullname())
          .receiverPhone(o.getPhone())
          .address(
              Stream.of(o.getSpeaddress(), o.getWard(), o.getCity())
                  .filter(Objects::nonNull)
                  .collect(Collectors.joining(", ")))
          .paymethod(o.getPaymethod())
          .totalQuantity(
              o.getItems() == null
                  ? 0
                  : o.getItems().stream()
                      .map(OrderDetail::getQuantity)
                      .filter(Objects::nonNull)
                      .mapToInt(Integer::intValue)
                      .sum());
    }
    return b.build();
  }
}
