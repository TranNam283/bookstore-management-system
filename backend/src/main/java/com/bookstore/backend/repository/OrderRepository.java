package com.bookstore.backend.repository;

import com.bookstore.backend.entities.Order;
import com.bookstore.backend.entities.User;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

@Repository
public interface OrderRepository extends JpaRepository<Order, String> {
  boolean existsByStaff(User staff);

  boolean existsByUser(User user);

  boolean existsByOrderPromotion_Id(String promotionId);

  boolean existsByOrderPromotion_Program_Id(String programId);

  Optional<Order> findByUserIdAndOrderCode(String userId, String orderCode);

  Page<Order> findByUserIdAndStatus(String userId, Integer status, Pageable pageable);

  Page<Order> findByUserIdAndStatusGreaterThanEqual(String userId, int status, Pageable pageable);

  // tất cả đơn của khách (kể cả đơn chờ thanh toán để khách thanh toán lại / hủy)
  Page<Order> findByUserId(String userId, Pageable pageable);

  Page<Order> findByStatus(Integer status, Pageable pageable);

  Optional<Order> findByOrderCode(String orderCode);

  // tìm đơn hàng status
  List<Order> findByStatusAndCreatedAtBefore(Integer status, LocalDateTime createdAt);
}
