package com.bookstore.backend.controller;

import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.util.List;
import java.util.Map;
import java.util.concurrent.TimeUnit;
import org.springframework.core.io.ClassPathResource;
import org.springframework.http.CacheControl;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.CrossOrigin;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * Danh sách tỉnh/thành và phường/xã (sau sáp nhập 2025) cho form địa chỉ giao hàng.
 *
 * <p>Dữ liệu lưu sẵn trong {@code resources/data/provinces-vn.json} và đọc một lần vào RAM, nên
 * trang thanh toán không phụ thuộc vào API bên ngoài (trước đây gọi vietnamlabs.com, khi API đó lỗi
 * hoặc bị chặn thì khách không chọn được tỉnh/phường và không đặt được hàng).
 */
@RestController
@RequestMapping("/api/province")
@CrossOrigin(origins = "*")
public class ProvinceController {

  private static final String DATA_FILE = "data/provinces-vn.json";

  private final List<Map<String, Object>> provinces;

  public ProvinceController(ObjectMapper mapper) {
    try (InputStream in = new ClassPathResource(DATA_FILE).getInputStream()) {
      this.provinces = List.copyOf(mapper.readValue(in, new TypeReference<>() {}));
    } catch (IOException e) {
      throw new UncheckedIOException("Không đọc được " + DATA_FILE, e);
    }
  }

  // Giữ dạng {success, data} giống API cũ để frontend không phải đổi cách đọc
  @GetMapping
  public ResponseEntity<Map<String, Object>> getProvinces() {
    return ResponseEntity.ok()
        .cacheControl(CacheControl.maxAge(1, TimeUnit.DAYS).cachePublic())
        .body(Map.of("success", true, "data", provinces));
  }
}
