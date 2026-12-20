package com.bookstore.backend.repository;

import com.bookstore.backend.entities.Voucher;
import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface VoucherRepository extends JpaRepository<Voucher, String> {
  Optional<Voucher> findByCode(String code);

  boolean existsByCode(String code);

  boolean existsByCodeAndIdNot(String code, String id);

  List<Voucher> findByProgram_Id(String programId);

  /**
   * Tăng 1 lượt dùng NẾU còn lượt (một câu UPDATE có điều kiện nên 2 khách đặt cùng lúc không thể
   * dùng quá số lượt). Trả về 0 nếu mã đã hết lượt.
   *
   * <p>Không dùng clearAutomatically: câu lệnh chạy giữa transaction tạo hóa đơn, xóa persistence
   * context sẽ làm hóa đơn / sách đang xử lý bị tách khỏi session.
   */
  @Modifying
  @Query(
      "update Voucher v set v.usedCount = v.usedCount + 1"
          + " where v.id = :id and v.usedCount < v.usageLimit")
  int increaseUsage(@Param("id") String id);

  /** Hoàn 1 lượt dùng (đơn bị hủy / đơn MoMo hết hạn). */
  @Modifying
  @Query("update Voucher v set v.usedCount = v.usedCount - 1 where v.id = :id and v.usedCount > 0")
  int decreaseUsage(@Param("id") String id);
}
