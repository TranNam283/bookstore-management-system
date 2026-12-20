package com.bookstore.backend.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.bookstore.backend.cache.DataCacheRegistry;
import com.bookstore.backend.entities.Order;
import com.bookstore.backend.entities.PromotionProgram;
import com.bookstore.backend.entities.User;
import com.bookstore.backend.entities.Voucher;
import com.bookstore.backend.entities.VoucherUsage;
import com.bookstore.backend.repository.PromotionProgramRepository;
import com.bookstore.backend.repository.UserRepository;
import com.bookstore.backend.repository.VoucherRepository;
import com.bookstore.backend.repository.VoucherUsageRepository;
import com.bookstore.backend.service.VoucherService.VoucherQuote;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;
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
class VoucherServiceTest {

  private static final LocalDateTime NOW = LocalDateTime.of(2026, 12, 10, 10, 0);

  @Mock private VoucherRepository voucherRepository;
  @Mock private VoucherUsageRepository usageRepository;
  @Mock private PromotionProgramRepository programRepository;
  @Mock private UserRepository userRepository;

  private VoucherService voucherService;
  private Voucher sale50k;

  private static Voucher voucher(String code, String type, double value, Double max, double min) {
    // thời gian, trạng thái lấy theo chương trình chứa voucher
    PromotionProgram program =
        PromotionProgram.builder()
            .id("g-" + code)
            .code("CT-" + code)
            .name("Chương trình " + code)
            .startAt(NOW.minusDays(1))
            .endAt(NOW.plusDays(1))
            .status(1)
            .build();
    return Voucher.builder()
        .program(program)
        .id("v-" + code)
        .code(code)
        .name(code)
        .discountType(type)
        .discountValue(value)
        .maxDiscount(max)
        .minOrderValue(min)
        .usageLimit(10)
        .usedCount(0)
        .perUserLimit(1)
        .build();
  }

  @BeforeEach
  void setup() {
    sale50k = voucher("SALE50K", "FIXED", 50000, null, 300000);
    when(voucherRepository.findByCode("SALE50K")).thenReturn(Optional.of(sale50k));
    when(voucherRepository.findAll(any(Sort.class))).thenReturn(List.of(sale50k));
    when(usageRepository.findAllByOrderByUsedAtDesc()).thenReturn(List.of());
    voucherService =
        new VoucherService(
            voucherRepository,
            usageRepository,
            programRepository,
            userRepository,
            new DataCacheRegistry()) {
          @Override
          protected LocalDateTime now() {
            return NOW;
          }
        };
  }

  @Test
  void validate_shouldReturnDiscountWhenConditionsMet() {
    VoucherQuote quote = voucherService.validate(" sale50k ", "u1", 350000);
    assertEquals(50000, quote.discount());
    assertEquals("SALE50K", quote.voucher().getCode());
  }

  @Test
  void computeDiscount_percentWithCap() {
    assertEquals(30000, VoucherService.computeDiscount("PERCENT", 10.0, 30000.0, 500000));
    assertEquals(15000, VoucherService.computeDiscount("PERCENT", 10.0, 30000.0, 150000));
    assertEquals(40000, VoucherService.computeDiscount("FIXED", 50000.0, null, 40000)); // <= đơn
  }

  // Mỗi điều kiện sai có một thông báo riêng
  @Test
  void validate_shouldRejectInvalidCases() {
    when(voucherRepository.findByCode("NOPE")).thenReturn(Optional.empty());
    assertEquals(
        "Mã giảm giá không tồn tại",
        assertThrows(
                IllegalArgumentException.class, () -> voucherService.validate("NOPE", "u1", 1e6))
            .getMessage());

    // chưa đủ giá trị tối thiểu
    assertTrue(
        assertThrows(
                IllegalArgumentException.class,
                () -> voucherService.validate("SALE50K", "u1", 200000))
            .getMessage()
            .contains("giá trị tối thiểu"));

    // khách đã dùng đủ số lần
    when(usageRepository.countByVoucher_IdAndUser_Id("v-SALE50K", "u1")).thenReturn(1L);
    assertTrue(
        assertThrows(
                IllegalArgumentException.class,
                () -> voucherService.validate("SALE50K", "u1", 400000))
            .getMessage()
            .startsWith("Bạn đã dùng mã này"));

    // hết lượt
    sale50k.setUsedCount(10);
    assertEquals(
        "Mã giảm giá đã hết lượt sử dụng",
        assertThrows(
                IllegalArgumentException.class,
                () -> voucherService.validate("SALE50K", "u2", 400000))
            .getMessage());

    // chương trình hết hạn / tạm dừng
    sale50k.setUsedCount(0);
    sale50k.getProgram().setEndAt(NOW.minusMinutes(1));
    assertEquals(
        "Mã giảm giá đã hết hạn",
        assertThrows(
                IllegalArgumentException.class,
                () -> voucherService.validate("SALE50K", "u2", 400000))
            .getMessage());
    sale50k.getProgram().setEndAt(NOW.plusDays(1));
    sale50k.getProgram().setStatus(0);
    assertEquals(
        "Mã giảm giá đang tạm dừng",
        assertThrows(
                IllegalArgumentException.class,
                () -> voucherService.validate("SALE50K", "u2", 400000))
            .getMessage());
  }

  // Tăng lượt dùng bằng câu UPDATE có điều kiện: trả về 0 nghĩa là vừa hết lượt -> báo lỗi
  @Test
  void recordUsage_shouldFailWhenSoldOutConcurrently() {
    Order order = Order.builder().id("o1").build();
    User user = User.builder().id("u1").build();
    when(voucherRepository.increaseUsage("v-SALE50K")).thenReturn(0);
    assertThrows(
        IllegalStateException.class, () -> voucherService.recordUsage(order, sale50k, 50000, user));
    verify(usageRepository, never()).save(any());

    when(voucherRepository.increaseUsage("v-SALE50K")).thenReturn(1);
    voucherService.recordUsage(order, sale50k, 50000, user);
    verify(usageRepository).save(any(VoucherUsage.class));
  }

  // Hủy đơn -> hoàn 1 lượt và xóa lịch sử dùng mã
  @Test
  void release_shouldGiveBackUsage() {
    VoucherUsage usage =
        VoucherUsage.builder().id("vu1").voucher(sale50k).discountAmount(50000.0).build();
    when(usageRepository.findByOrder_Id("o1")).thenReturn(Optional.of(usage));

    voucherService.release("o1");

    verify(voucherRepository).decreaseUsage("v-SALE50K");
    verify(usageRepository).delete(usage);
  }

  @Test
  void getAll_shouldMarkSoldOut() {
    sale50k.setUsedCount(10);
    assertEquals("SOLD_OUT", voucherService.getAll().get(0).getState());
    assertEquals(0, voucherService.getAll().get(0).getRemaining());
  }
}
