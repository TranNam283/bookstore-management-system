package com.bookstore.backend.service;

import com.bookstore.backend.cache.CacheNames;
import com.bookstore.backend.cache.DataCacheRegistry;
import com.bookstore.backend.cache.ListCache;
import com.bookstore.backend.dto.PromotionDTO;
import com.bookstore.backend.dto.PromotionProgramDTO;
import com.bookstore.backend.dto.VoucherDTO;
import com.bookstore.backend.dto.search.AdvancedSearchRequest;
import com.bookstore.backend.dto.search.SearchResponse;
import com.bookstore.backend.entities.PromotionProgram;
import com.bookstore.backend.repository.OrderDetailRepository;
import com.bookstore.backend.repository.OrderRepository;
import com.bookstore.backend.repository.PromotionProgramRepository;
import com.bookstore.backend.repository.PromotionRepository;
import com.bookstore.backend.repository.UserRepository;
import com.bookstore.backend.repository.VoucherRepository;
import com.bookstore.backend.repository.VoucherUsageRepository;
import com.bookstore.backend.utils.AdvancedFilter;
import jakarta.persistence.EntityNotFoundException;
import java.time.LocalDateTime;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;
import org.springframework.data.domain.Sort;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Chương trình khuyến mãi, gồm 3 phần: giảm theo sản phẩm, giảm theo hóa đơn và voucher. Thêm / sửa
 * / tạm dừng / xóa chương trình, danh sách cache trên RAM, tìm kiếm nâng cao. Từng phần được thêm /
 * sửa ở {@link PromotionService} (quy tắc giảm) và {@link VoucherService} (voucher).
 */
@Service
public class PromotionProgramService {

  private final PromotionProgramRepository programRepository;
  private final PromotionRepository promotionRepository;
  private final VoucherRepository voucherRepository;
  private final OrderDetailRepository orderDetailRepository;
  private final OrderRepository orderRepository;
  private final VoucherUsageRepository usageRepository;
  private final UserRepository userRepository;
  private final PromotionService promotionService;
  private final VoucherService voucherService;
  private final DataCacheRegistry cacheRegistry;
  private final ListCache<PromotionProgramDTO> programCache;
  private final AdvancedFilter<PromotionProgramDTO> programFilter = buildFilter();

  public PromotionProgramService(
      PromotionProgramRepository programRepository,
      PromotionRepository promotionRepository,
      VoucherRepository voucherRepository,
      OrderDetailRepository orderDetailRepository,
      OrderRepository orderRepository,
      VoucherUsageRepository usageRepository,
      UserRepository userRepository,
      PromotionService promotionService,
      VoucherService voucherService,
      DataCacheRegistry cacheRegistry) {
    this.programRepository = programRepository;
    this.promotionRepository = promotionRepository;
    this.voucherRepository = voucherRepository;
    this.orderDetailRepository = orderDetailRepository;
    this.orderRepository = orderRepository;
    this.usageRepository = usageRepository;
    this.userRepository = userRepository;
    this.promotionService = promotionService;
    this.voucherService = voucherService;
    this.cacheRegistry = cacheRegistry;
    this.programCache =
        cacheRegistry.register(
            CacheNames.PROMOTION_PROGRAMS,
            () ->
                programRepository.findAll(Sort.by("startAt").descending()).stream()
                    .map(PromotionProgramService::toDTO)
                    .collect(Collectors.toList()));
  }

  private static PromotionProgramDTO toDTO(PromotionProgram g) {
    return PromotionProgramDTO.builder()
        .id(g.getId())
        .code(g.getCode())
        .name(g.getName())
        .description(g.getDescription())
        .startAt(g.getStartAt())
        .endAt(g.getEndAt())
        .status(g.getStatus())
        .createdByName(g.getCreatedBy() != null ? g.getCreatedBy().getFullname() : null)
        .createdAt(g.getCreatedAt())
        .build();
  }

  protected LocalDateTime now() {
    return LocalDateTime.now();
  }

  // ===================================================== danh sách (RAM)

  /** Danh sách chương trình: trạng thái tại thời điểm gọi và số phần của từng chương trình. */
  public List<PromotionProgramDTO> getAll() {
    LocalDateTime now = now();
    Map<String, List<PromotionDTO>> rulesByProgram =
        promotionService.getAll().stream()
            .collect(Collectors.groupingBy(PromotionDTO::getProgramId));
    Map<String, Long> vouchersByProgram =
        voucherService.getAll().stream()
            .collect(Collectors.groupingBy(VoucherDTO::getProgramId, Collectors.counting()));
    return programCache.get().stream()
        .map(
            g -> {
              List<PromotionDTO> rules = rulesByProgram.getOrDefault(g.getId(), List.of());
              int orderRules = (int) rules.stream().filter(PromotionService::isOrderScope).count();
              return g.toBuilder()
                  .state(PromotionService.stateOf(g.getStatus(), g.getStartAt(), g.getEndAt(), now))
                  .productRuleCount(rules.size() - orderRules)
                  .orderRuleCount(orderRules)
                  .voucherCount(vouchersByProgram.getOrDefault(g.getId(), 0L).intValue())
                  .build();
            })
        .collect(Collectors.toList());
  }

  public PromotionProgramDTO getById(String id) {
    return getAll().stream()
        .filter(g -> g.getId().equals(id))
        .findFirst()
        .orElseThrow(() -> new EntityNotFoundException("Chương trình khuyến mãi không tìm thấy"));
  }

  /** Quy tắc giảm -> chương trình chứa nó (để tính hiệu quả từ hóa đơn). */
  public Map<String, String> programOfRules() {
    return promotionService.getAll().stream()
        .collect(Collectors.toMap(PromotionDTO::getId, PromotionDTO::getProgramId));
  }

  /** Mã voucher -> chương trình chứa nó (hóa đơn lưu mã voucher đã dùng). */
  public Map<String, String> programOfVouchers() {
    return voucherService.getAll().stream()
        .collect(Collectors.toMap(VoucherDTO::getCode, VoucherDTO::getProgramId));
  }

  // ===================================================== tìm kiếm nâng cao

  private static AdvancedFilter<PromotionProgramDTO> buildFilter() {
    return new AdvancedFilter<PromotionProgramDTO>()
        .text("code", PromotionProgramDTO::getCode)
        .text("name", PromotionProgramDTO::getName)
        .text("state", PromotionProgramDTO::getState)
        .number("status", PromotionProgramDTO::getStatus)
        .number("productRuleCount", PromotionProgramDTO::getProductRuleCount)
        .number("orderRuleCount", PromotionProgramDTO::getOrderRuleCount)
        .number("voucherCount", PromotionProgramDTO::getVoucherCount)
        .number("orderCount", PromotionProgramDTO::getOrderCount)
        .number("discountTotal", PromotionProgramDTO::getDiscountTotal)
        .number("revenue", PromotionProgramDTO::getRevenue)
        .date("startAt", PromotionProgramDTO::getStartAt)
        .date("endAt", PromotionProgramDTO::getEndAt)
        .keyword(PromotionProgramDTO::getCode, PromotionProgramDTO::getName);
  }

  /**
   * Tìm kiếm trên danh sách RAM. {@code effects}: hiệu quả từng chương trình (số đơn, tiền giảm,
   * doanh thu) do thống kê tính từ cache hóa đơn.
   */
  public SearchResponse<PromotionProgramDTO> search(
      AdvancedSearchRequest request, Map<String, PromotionProgramDTO> effects) {
    List<PromotionProgramDTO> list = getAll().stream().map(g -> withEffect(g, effects)).toList();
    return programFilter.search(
        list, request, "startAt", PromotionProgramService::summarize, programCache.getLoadedAt());
  }

  public static PromotionProgramDTO withEffect(
      PromotionProgramDTO g, Map<String, PromotionProgramDTO> effects) {
    PromotionProgramDTO e = effects == null ? null : effects.get(g.getId());
    if (e != null) {
      g.setOrderCount(e.getOrderCount());
      g.setDiscountTotal(e.getDiscountTotal());
      g.setRevenue(e.getRevenue());
    }
    return g;
  }

  private static Map<String, Object> summarize(List<PromotionProgramDTO> list) {
    Map<String, Long> byState =
        list.stream()
            .collect(Collectors.groupingBy(PromotionProgramDTO::getState, Collectors.counting()));
    Map<String, Object> summary = new LinkedHashMap<>();
    summary.put("count", list.size());
    summary.put("running", byState.getOrDefault(PromotionService.RUNNING, 0L));
    summary.put("upcoming", byState.getOrDefault(PromotionService.UPCOMING, 0L));
    summary.put("ended", byState.getOrDefault(PromotionService.ENDED, 0L));
    summary.put("paused", byState.getOrDefault(PromotionService.PAUSED, 0L));
    summary.put("orderCount", list.stream().mapToLong(PromotionProgramDTO::getOrderCount).sum());
    summary.put(
        "discountTotal", list.stream().mapToDouble(PromotionProgramDTO::getDiscountTotal).sum());
    summary.put("revenue", list.stream().mapToDouble(PromotionProgramDTO::getRevenue).sum());
    return summary;
  }

  // ===================================================== thêm / sửa / tạm dừng / xóa

  private void validate(PromotionProgramDTO dto, String currentId) {
    if (dto.getCode() == null || !dto.getCode().trim().matches("[A-Za-z0-9_-]{3,30}")) {
      throw new IllegalArgumentException(
          "Mã chương trình gồm 3 - 30 ký tự chữ, số, dấu gạch (ví dụ KM-TET2027)");
    }
    if (dto.getName() == null || dto.getName().isBlank()) {
      throw new IllegalArgumentException("Tên chương trình không được để trống");
    }
    if (dto.getStartAt() == null || dto.getEndAt() == null) {
      throw new IllegalArgumentException("Phải chọn thời gian bắt đầu và kết thúc");
    }
    if (!dto.getEndAt().isAfter(dto.getStartAt())) {
      throw new IllegalArgumentException("Thời gian kết thúc phải sau thời gian bắt đầu");
    }
    String code = dto.getCode().trim().toUpperCase();
    boolean duplicated =
        currentId == null
            ? programRepository.existsByCode(code)
            : programRepository.existsByCodeAndIdNot(code, currentId);
    if (duplicated) {
      throw new IllegalArgumentException("Mã chương trình đã tồn tại");
    }
  }

  private static void apply(PromotionProgram g, PromotionProgramDTO dto) {
    g.setCode(dto.getCode().trim().toUpperCase());
    g.setName(dto.getName().trim());
    g.setDescription(
        dto.getDescription() == null || dto.getDescription().isBlank()
            ? null
            : dto.getDescription().trim());
    g.setStartAt(dto.getStartAt());
    g.setEndAt(dto.getEndAt());
    if (dto.getStatus() != null) {
      g.setStatus(dto.getStatus());
    }
  }

  private PromotionProgram find(String id) {
    return programRepository
        .findById(id)
        .orElseThrow(() -> new EntityNotFoundException("Chương trình khuyến mãi không tìm thấy"));
  }

  /**
   * Tạo chương trình, kèm luôn các phần gửi lên ({@code dto.rules}: giảm theo sản phẩm / theo hóa
   * đơn, {@code dto.vouchers}). Cùng 1 giao dịch: một phần sai thì không tạo gì cả.
   */
  @Transactional
  public PromotionProgramDTO create(PromotionProgramDTO dto, String staffId) {
    validate(dto, null);
    PromotionProgram program = new PromotionProgram();
    apply(program, dto);
    program.setCreatedAt(LocalDateTime.now());
    if (staffId != null) {
      program.setCreatedBy(userRepository.findById(staffId).orElse(null));
    }
    PromotionProgram saved = programRepository.save(program);

    List<PromotionDTO> rules = dto.getRules() == null ? List.of() : dto.getRules();
    for (int i = 0; i < rules.size(); i++) {
      PromotionDTO rule = rules.get(i);
      rule.setProgramId(saved.getId());
      String part =
          PromotionService.isOrderScope(rule) ? "Giảm theo hóa đơn" : "Giảm theo sản phẩm";
      try {
        promotionService.create(rule, staffId);
      } catch (IllegalArgumentException e) {
        throw new IllegalArgumentException(part + " (dòng " + (i + 1) + "): " + e.getMessage());
      }
    }
    for (VoucherDTO voucher :
        dto.getVouchers() == null ? List.<VoucherDTO>of() : dto.getVouchers()) {
      voucher.setProgramId(saved.getId());
      try {
        voucherService.create(voucher, staffId);
      } catch (IllegalArgumentException e) {
        throw new IllegalArgumentException("Voucher " + voucher.getCode() + ": " + e.getMessage());
      }
    }
    cacheRegistry.invalidate(CacheNames.PROMOTION_PROGRAMS);
    return toDTO(saved);
  }

  @Transactional
  public PromotionProgramDTO update(String id, PromotionProgramDTO dto) {
    PromotionProgram program = find(id);
    validate(dto, id);
    apply(program, dto);
    PromotionProgram saved = programRepository.save(program);
    // thời gian / trạng thái / tên của chương trình dùng ở giá sách, mã giảm giá và dòng hóa đơn
    cacheRegistry.invalidate(
        CacheNames.PROMOTION_PROGRAMS,
        CacheNames.PROMOTIONS,
        CacheNames.VOUCHERS,
        CacheNames.ORDERS);
    return toDTO(saved);
  }

  @Transactional
  public PromotionProgramDTO updateStatus(String id, Integer status) {
    if (status == null || (status != 0 && status != 1)) {
      throw new IllegalArgumentException("Trạng thái chỉ nhận 1 (bật) hoặc 0 (tạm dừng)");
    }
    PromotionProgram program = find(id);
    program.setStatus(status);
    PromotionProgram saved = programRepository.save(program);
    cacheRegistry.invalidate(
        CacheNames.PROMOTION_PROGRAMS, CacheNames.PROMOTIONS, CacheNames.VOUCHERS);
    return toDTO(saved);
  }

  /** Xóa chương trình chưa áp dụng cho hóa đơn nào, kèm các quy tắc giảm và voucher của nó. */
  @Transactional
  public void delete(String id) {
    if (!programRepository.existsById(id)) {
      throw new EntityNotFoundException("Chương trình khuyến mãi không tìm thấy");
    }
    if (orderDetailRepository.existsByPromotion_Program_Id(id)
        || orderRepository.existsByOrderPromotion_Program_Id(id)
        || usageRepository.existsByVoucher_Program_Id(id)) {
      throw new IllegalStateException(
          "Chương trình đã được áp dụng cho hóa đơn nên không thể xóa, hãy chuyển sang tạm dừng");
    }
    promotionRepository.deleteAll(promotionRepository.findByProgram_Id(id));
    voucherRepository.deleteAll(voucherRepository.findByProgram_Id(id));
    programRepository.deleteById(id);
    cacheRegistry.invalidate(
        CacheNames.PROMOTION_PROGRAMS, CacheNames.PROMOTIONS, CacheNames.VOUCHERS);
  }
}
