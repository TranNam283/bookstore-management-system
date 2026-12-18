package com.bookstore.backend.repository;

import com.bookstore.backend.entities.PromotionProgram;
import org.springframework.data.jpa.repository.JpaRepository;

public interface PromotionProgramRepository extends JpaRepository<PromotionProgram, String> {
  boolean existsByCode(String code);

  boolean existsByCodeAndIdNot(String code, String id);
}
