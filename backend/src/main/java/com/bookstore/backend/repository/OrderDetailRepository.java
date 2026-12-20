package com.bookstore.backend.repository;

import com.bookstore.backend.entities.Book;
import com.bookstore.backend.entities.OrderDetail;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

@Repository
public interface OrderDetailRepository extends JpaRepository<OrderDetail, String> {
  boolean existsByBook(Book book);

  boolean existsByPromotion_Id(String promotionId);

  boolean existsByPromotion_Program_Id(String programId);

  @Query(
      """
                SELECT SUM(od.quantity)
                FROM OrderDetail od
                WHERE od.book.id = :bookId AND od.order.status = 3
            """)
  Long findTotalSoldByBook(@Param("bookId") String bookId);
}
