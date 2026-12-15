package com.bookstore.backend.dto;

import java.time.LocalDateTime;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

/** Một dòng hành trình vận đơn. */
@Data
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class ShipmentEventDTO {
  private String status;
  private String description;
  private String location;
  private LocalDateTime createdAt;
}
