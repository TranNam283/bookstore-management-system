package com.bookstore.backend.controller;

import com.bookstore.backend.dto.ShipmentDTO;
import com.bookstore.backend.service.CarrierSimulatorService;
import java.util.List;
import java.util.Map;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

/** Trang giả lập đơn vị vận chuyển (bên thứ 3): xem vận đơn, báo lấy hàng / giao hàng. */
@RestController
@RequestMapping("/api/carrier-sim")
@CrossOrigin(origins = "*")
public class CarrierSimulatorController {

  private final CarrierSimulatorService carrierSimulatorService;

  public CarrierSimulatorController(CarrierSimulatorService carrierSimulatorService) {
    this.carrierSimulatorService = carrierSimulatorService;
  }

  @GetMapping("/shipments")
  public ResponseEntity<List<ShipmentDTO>> getShipments(
      @RequestParam(required = false) String status) {
    return ResponseEntity.ok(carrierSimulatorService.getShipments(status));
  }

  // body: {"status": "PICKED_UP" | "DELIVERING" | "DELIVERED" | "FAILED", "note": "...",
  // "location": "..."}
  @PostMapping("/shipments/{trackingCode}/events")
  public ResponseEntity<ShipmentDTO> pushEvent(
      @PathVariable String trackingCode, @RequestBody Map<String, String> body) {
    return ResponseEntity.ok(
        carrierSimulatorService.pushEvent(
            trackingCode, body.get("status"), body.get("note"), body.get("location")));
  }
}
