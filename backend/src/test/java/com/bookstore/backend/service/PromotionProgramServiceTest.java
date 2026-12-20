package com.bookstore.backend.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.bookstore.backend.cache.DataCacheRegistry;
import com.bookstore.backend.dto.PromotionDTO;
import com.bookstore.backend.dto.PromotionProgramDTO;
import com.bookstore.backend.dto.VoucherDTO;
import com.bookstore.backend.entities.Promotion;
import com.bookstore.backend.entities.PromotionProgram;
import com.bookstore.backend.entities.Voucher;
import com.bookstore.backend.repository.OrderDetailRepository;
import com.bookstore.backend.repository.OrderRepository;
import com.bookstore.backend.repository.PromotionProgramRepository;
import com.bookstore.backend.repository.PromotionRepository;
import com.bookstore.backend.repository.UserRepository;
import com.bookstore.backend.repository.VoucherRepository;
import com.bookstore.backend.repository.VoucherUsageRepository;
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
class PromotionProgramServiceTest {

  private static final LocalDateTime NOW = LocalDateTime.of(2026, 12, 20, 10, 0);

  @Mock private PromotionProgramRepository programRepository;
  @Mock private PromotionRepository promotionRepository;
  @Mock private VoucherRepository voucherRepository;
  @Mock private OrderDetailRepository orderDetailRepository;
  @Mock private OrderRepository orderRepository;
  @Mock private VoucherUsageRepository usageRepository;
  @Mock private UserRepository userRepository;
  @Mock private PromotionService promotionService;
  @Mock private VoucherService voucherService;

  private PromotionProgramService programService;

  private static PromotionProgram program(String id, LocalDateTime start, LocalDateTime end) {
    return PromotionProgram.builder()
        .id(id)
        .code(id.toUpperCase())
        .name("Chương trình " + id)
        .startAt(start)
        .endAt(end)
        .status(1)
        .build();
  }

  private static PromotionDTO rule(String id, String programId, String scope) {
    return PromotionDTO.builder().id(id).programId(programId).scope(scope).build();
  }

  @BeforeEach
  void setup() {
    // "xmas" đang chạy, gồm đủ 3 phần; "tet" sắp diễn ra, chỉ có giảm theo sản phẩm
    when(programRepository.findAll(any(Sort.class)))
        .thenReturn(
            List.of(
                program("xmas", NOW.minusDays(5), NOW.plusDays(5)),
                program("tet", NOW.plusDays(20), NOW.plusDays(40))));
    when(promotionService.getAll())
        .thenReturn(
            List.of(
                rule("r1", "xmas", "CATEGORY"),
                rule("r2", "xmas", "ORDER"),
                rule("r3", "xmas", "ORDER"),
                rule("r4", "tet", "BOOK")));
    when(voucherService.getAll())
        .thenReturn(List.of(VoucherDTO.builder().id("v1").code("XMAS").programId("xmas").build()));
    programService =
        new PromotionProgramService(
            programRepository,
            promotionRepository,
            voucherRepository,
            orderDetailRepository,
            orderRepository,
            usageRepository,
            userRepository,
            promotionService,
            voucherService,
            new DataCacheRegistry()) {
          @Override
          protected LocalDateTime now() {
            return NOW;
          }
        };
  }

  // Danh sách chương trình: trạng thái theo thời gian và số phần của từng chương trình
  @Test
  void getAll_shouldCountThreePartsAndComputeState() {
    PromotionProgramDTO xmas = programService.getById("xmas");
    assertEquals("RUNNING", xmas.getState());
    assertEquals(1, xmas.getProductRuleCount());
    assertEquals(2, xmas.getOrderRuleCount());
    assertEquals(1, xmas.getVoucherCount());

    PromotionProgramDTO tet = programService.getById("tet");
    assertEquals("UPCOMING", tet.getState());
    assertEquals(1, tet.getProductRuleCount());
    assertEquals(0, tet.getVoucherCount());

    assertEquals("xmas", programService.programOfVouchers().get("XMAS"));
    assertEquals("tet", programService.programOfRules().get("r4"));
  }

  @Test
  void create_shouldValidateInput() {
    PromotionProgramDTO dto =
        PromotionProgramDTO.builder()
            .code("x") // mã quá ngắn
            .name("Tết 2027")
            .startAt(NOW)
            .endAt(NOW.plusDays(10))
            .build();
    assertThrows(IllegalArgumentException.class, () -> programService.create(dto, null));

    dto.setCode("km-tet2027");
    dto.setEndAt(NOW.minusDays(1)); // kết thúc trước khi bắt đầu
    assertThrows(IllegalArgumentException.class, () -> programService.create(dto, null));

    dto.setEndAt(NOW.plusDays(10));
    when(programRepository.existsByCode("KM-TET2027")).thenReturn(true); // trùng mã
    assertThrows(IllegalArgumentException.class, () -> programService.create(dto, null));

    when(programRepository.existsByCode("KM-TET2027")).thenReturn(false);
    when(programRepository.save(any(PromotionProgram.class))).thenAnswer(i -> i.getArgument(0));
    PromotionProgramDTO saved = programService.create(dto, null);
    assertEquals("KM-TET2027", saved.getCode()); // mã viết hoa
    assertEquals(1, saved.getStatus());
  }

  @Test
  void updateStatus_shouldOnlyAcceptOnOrOff() {
    assertThrows(IllegalArgumentException.class, () -> programService.updateStatus("xmas", 2));
  }

  // Chương trình đã áp vào hóa đơn (bất kỳ phần nào) thì không được xóa
  @Test
  void delete_shouldRejectUsedProgram() {
    when(programRepository.existsById("xmas")).thenReturn(true);
    when(usageRepository.existsByVoucher_Program_Id("xmas")).thenReturn(true);
    assertThrows(IllegalStateException.class, () -> programService.delete("xmas"));
    verify(programRepository, never()).deleteById("xmas");
  }

  // Chưa dùng: xóa luôn các quy tắc giảm và voucher của chương trình
  @Test
  void delete_shouldRemoveRulesAndVouchers() {
    List<Promotion> rules = List.of(Promotion.builder().id("r4").build());
    List<Voucher> vouchers = List.of();
    when(programRepository.existsById("tet")).thenReturn(true);
    when(promotionRepository.findByProgram_Id("tet")).thenReturn(rules);
    when(voucherRepository.findByProgram_Id("tet")).thenReturn(vouchers);

    programService.delete("tet");

    verify(promotionRepository).deleteAll(rules);
    verify(voucherRepository).deleteAll(vouchers);
    verify(programRepository).deleteById("tet");
  }

  private void givenSaveAssignsId() {
    when(programRepository.save(any(PromotionProgram.class)))
        .thenAnswer(
            i -> {
              PromotionProgram g = i.getArgument(0);
              g.setId("new");
              return g;
            });
  }

  private static PromotionProgramDTO.PromotionProgramDTOBuilder noel() {
    return PromotionProgramDTO.builder()
        .code("KM-NOEL")
        .name("Noel")
        .startAt(NOW)
        .endAt(NOW.plusDays(3));
  }

  // Tạo chương trình kèm 3 phần: từng phần được gắn vào chương trình vừa tạo
  @Test
  void create_withParts_shouldAttachEachPart() {
    givenSaveAssignsId();
    PromotionDTO productRule = PromotionDTO.builder().scope("ALL").build();
    PromotionDTO orderRule = PromotionDTO.builder().scope("ORDER").build();
    VoucherDTO voucher = VoucherDTO.builder().code("NOEL50").build();

    programService.create(
        noel().rules(List.of(productRule, orderRule)).vouchers(List.of(voucher)).build(), "nv1");

    verify(promotionService).create(productRule, "nv1");
    verify(promotionService).create(orderRule, "nv1");
    verify(voucherService).create(voucher, "nv1");
    assertEquals("new", orderRule.getProgramId());
    assertEquals("new", voucher.getProgramId());
  }

  // Một phần sai -> báo rõ phần nào (cả giao dịch không được lưu)
  @Test
  void create_withParts_shouldReportInvalidPart() {
    givenSaveAssignsId();
    PromotionDTO orderRule = PromotionDTO.builder().scope("ORDER").build();
    when(promotionService.create(orderRule, null))
        .thenThrow(new IllegalArgumentException("Mức giảm phải lớn hơn 0"));

    IllegalArgumentException e =
        assertThrows(
            IllegalArgumentException.class,
            () -> programService.create(noel().rules(List.of(orderRule)).build(), null));
    assertEquals("Giảm theo hóa đơn (dòng 1): Mức giảm phải lớn hơn 0", e.getMessage());
  }
}
