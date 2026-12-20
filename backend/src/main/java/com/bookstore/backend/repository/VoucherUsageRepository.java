package com.bookstore.backend.repository;

import com.bookstore.backend.entities.VoucherUsage;
import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;

public interface VoucherUsageRepository extends JpaRepository<VoucherUsage, String> {
  long countByVoucher_IdAndUser_Id(String voucherId, String userId);

  Optional<VoucherUsage> findByOrder_Id(String orderId);

  boolean existsByVoucher_Id(String voucherId);

  boolean existsByVoucher_Program_Id(String programId);

  List<VoucherUsage> findAllByOrderByUsedAtDesc();
}
