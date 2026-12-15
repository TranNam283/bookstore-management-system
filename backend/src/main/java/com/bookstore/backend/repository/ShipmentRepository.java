package com.bookstore.backend.repository;

import com.bookstore.backend.entities.Shipment;
import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

@Repository
public interface ShipmentRepository extends JpaRepository<Shipment, String> {
  Optional<Shipment> findByTrackingCode(String trackingCode);

  boolean existsByTrackingCode(String trackingCode);

  List<Shipment> findAllByOrderByCreatedAtDesc();

  List<Shipment> findByStatusOrderByCreatedAtDesc(String status);
}
