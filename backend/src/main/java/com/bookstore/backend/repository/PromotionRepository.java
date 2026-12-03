package com.bookstore.backend.repository;

import com.bookstore.backend.entities.Promotion;
import org.springframework.data.jpa.repository.JpaRepository;

public interface PromotionRepository extends JpaRepository<Promotion, String> {
  boolean existsByCode(String code);

  boolean existsByCodeAndIdNot(String code, String id);
}
