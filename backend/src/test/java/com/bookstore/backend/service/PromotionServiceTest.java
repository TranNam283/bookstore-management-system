package com.bookstore.backend.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.bookstore.backend.cache.DataCacheRegistry;
import com.bookstore.backend.dto.PromotionDTO;
import com.bookstore.backend.entities.Book;
import com.bookstore.backend.entities.Category;
import com.bookstore.backend.entities.Promotion;
import com.bookstore.backend.repository.BookRepository;
import com.bookstore.backend.repository.CategoryRepository;
import com.bookstore.backend.repository.OrderDetailRepository;
import com.bookstore.backend.repository.PromotionRepository;
import com.bookstore.backend.repository.UserRepository;
import com.bookstore.backend.service.PromotionService.AppliedDiscount;
import java.time.LocalDateTime;
import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.mockito.junit.jupiter.MockitoSettings;
import org.mockito.quality.Strictness;
import org.springframework.data.domain.Sort;

@ExtendWith(MockitoExtension.class)
@MockitoSettings(strictness = Strictness.LENIENT)
class PromotionServiceTest {

  private static final LocalDateTime NOW = LocalDateTime.of(2026, 12, 10, 10, 0);

  @Mock private PromotionRepository promotionRepository;
  @Mock private CategoryRepository categoryRepository;
  @Mock private BookRepository bookRepository;
  @Mock private OrderDetailRepository orderDetailRepository;
  @Mock private UserRepository userRepository;

  private PromotionService promotionService;
  private final Category novel = Category.builder().id("c-novel").name("Tiểu thuyết").build();
  private final Category sport = Category.builder().id("c-sport").name("Thể thao").build();
  private final Book hp = Book.builder().id("b-hp").title("Harry Potter").build();

  private static Promotion promotion(
      String id,
      String type,
      double value,
      Double max,
      String scope,
      LocalDateTime start,
      LocalDateTime end,
      int status) {
    return Promotion.builder()
        .id(id)
        .code(id.toUpperCase())
        .name("KM " + id)
        .discountType(type)
        .discountValue(value)
        .maxDiscount(max)
        .scope(scope)
        .startAt(start)
        .endAt(end)
        .status(status)
        .build();
  }

  @BeforeEach
  void setup() {
    Promotion allPercent =
        promotion("p-all", "PERCENT", 10, 30000.0, "ALL", NOW.minusDays(5), NOW.plusDays(5), 1);
    Promotion novelPercent =
        promotion(
            "p-novel", "PERCENT", 20, 50000.0, "CATEGORY", NOW.minusDays(1), NOW.plusDays(1), 1);
    novelPercent.setCategories(List.of(novel));
    Promotion hpFixed =
        promotion("p-hp", "FIXED", 40000, null, "BOOK", NOW.minusDays(1), NOW.plusDays(1), 1);
    hpFixed.setBooks(List.of(hp));
    Promotion paused =
        promotion("p-paused", "PERCENT", 90, null, "ALL", NOW.minusDays(1), NOW.plusDays(1), 0);
    Promotion ended =
        promotion("p-ended", "PERCENT", 80, null, "ALL", NOW.minusDays(9), NOW.minusDays(1), 1);
    Promotion upcoming =
        promotion("p-next", "PERCENT", 70, null, "ALL", NOW.plusDays(1), NOW.plusDays(9), 1);
    when(promotionRepository.findAll(any(Sort.class)))
        .thenReturn(List.of(allPercent, novelPercent, hpFixed, paused, ended, upcoming));

    promotionService =
        new PromotionService(
            promotionRepository,
            categoryRepository,
            bookRepository,
            orderDetailRepository,
            userRepository,
            new DataCacheRegistry()) {
          @Override
          protected LocalDateTime now() {
            return NOW;
          }
        };
  }

  // Trạng thái tính theo thời điểm hiện tại
  @Test
  void getAll_shouldComputeStateByTime() {
    List<PromotionDTO> all = promotionService.getAll();
    assertEquals("RUNNING", find(all, "p-all").getState());
    assertEquals("PAUSED", find(all, "p-paused").getState());
    assertEquals("ENDED", find(all, "p-ended").getState());
    assertEquals("UPCOMING", find(all, "p-next").getState());
    assertEquals(3, promotionService.getRunning().size());
  }

  private static PromotionDTO find(List<PromotionDTO> list, String id) {
    return list.stream().filter(p -> p.getId().equals(id)).findFirst().orElseThrow();
  }

  // Chọn mức giảm có lợi nhất cho khách, bỏ qua chương trình tạm dừng / hết hạn / chưa tới
  @Test
  void discountFor_shouldPickBestRunningPromotion() {
    // sách thể thao 100.000: chỉ có ALL 10% = 10.000
    AppliedDiscount sportBook = promotionService.discountFor("b-x", sport.getId(), 100000, 0);
    assertEquals(10000, sportBook.discount());
    assertEquals("p-all", sportBook.promotionId());

    // tiểu thuyết 400.000: ALL 10% (trần 30.000) vs thể loại 20% (trần 50.000) -> 50.000
    AppliedDiscount novelBook = promotionService.discountFor("b-y", novel.getId(), 400000, 0);
    assertEquals(50000, novelBook.discount());
    assertEquals("p-novel", novelBook.promotionId());

    // Harry Potter (tiểu thuyết) 150.000: 20% = 30.000 vs giảm cố định 40.000 -> 40.000
    AppliedDiscount hpBook = promotionService.discountFor("b-hp", novel.getId(), 150000, 0);
    assertEquals(40000, hpBook.discount());
    assertEquals("p-hp", hpBook.promotionId());

    // giảm giá riêng của sách lớn hơn mọi chương trình -> giữ giảm giá của sách, không gắn KM
    AppliedDiscount own = promotionService.discountFor("b-x", sport.getId(), 100000, 25000);
    assertEquals(25000, own.discount());
    assertNull(own.promotionId());
  }

  @Test
  void unitDiscount_shouldRespectCapAndPrice() {
    PromotionDTO percent =
        PromotionDTO.builder()
            .discountType("PERCENT")
            .discountValue(50.0)
            .maxDiscount(20000.0)
            .build();
    assertEquals(20000, PromotionService.unitDiscount(percent, 100000));
    PromotionDTO fixed =
        PromotionDTO.builder().discountType("FIXED").discountValue(80000.0).build();
    assertEquals(50000, PromotionService.unitDiscount(fixed, 50000)); // không vượt giá sách
  }

  @Test
  void create_shouldValidateInput() {
    PromotionDTO dto =
        PromotionDTO.builder()
            .code("KM-TEST")
            .name("Test")
            .discountType("PERCENT")
            .discountValue(120.0)
            .scope("ALL")
            .startAt(NOW)
            .endAt(NOW.plusDays(1))
            .build();
    assertThrows(IllegalArgumentException.class, () -> promotionService.create(dto, null));

    dto.setDiscountValue(10.0);
    dto.setScope("CATEGORY"); // chưa chọn thể loại
    assertThrows(IllegalArgumentException.class, () -> promotionService.create(dto, null));

    dto.setScope("ALL");
    dto.setEndAt(NOW.minusDays(1)); // kết thúc trước khi bắt đầu
    assertThrows(IllegalArgumentException.class, () -> promotionService.create(dto, null));

    dto.setEndAt(NOW.plusDays(1));
    when(promotionRepository.existsByCode("KM-TEST")).thenReturn(true); // trùng mã
    assertThrows(IllegalArgumentException.class, () -> promotionService.create(dto, null));
  }

  // Chương trình đã áp vào hóa đơn thì không được xóa
  @Test
  void delete_shouldRejectUsedPromotion() {
    when(promotionRepository.existsById("p-all")).thenReturn(true);
    when(orderDetailRepository.existsByPromotion_Id("p-all")).thenReturn(true);
    assertThrows(IllegalStateException.class, () -> promotionService.delete("p-all"));
    verify(promotionRepository, never()).deleteById("p-all");
  }
}
