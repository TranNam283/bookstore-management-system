package com.bookstore.backend.repository;

import com.bookstore.backend.entities.Promotion;
import java.util.List;
import org.springframework.data.jpa.repository.JpaRepository;

public interface PromotionRepository extends JpaRepository<Promotion, String> {
  List<Promotion> findByProgram_Id(String programId);
}
