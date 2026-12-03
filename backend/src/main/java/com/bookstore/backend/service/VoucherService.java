package com.bookstore.backend.service;

import com.bookstore.backend.cache.CacheNames;
import com.bookstore.backend.cache.DataCacheRegistry;
import com.bookstore.backend.cache.ListCache;
import com.bookstore.backend.dto.VoucherDTO;
import com.bookstore.backend.dto.VoucherUsageDTO;
import com.bookstore.backend.dto.search.AdvancedSearchRequest;
import com.bookstore.backend.dto.search.SearchResponse;
import com.bookstore.backend.entities.Order;
import com.bookstore.backend.entities.User;
import com.bookstore.backend.entities.Voucher;
import com.bookstore.backend.entities.VoucherUsage;
import com.bookstore.backend.repository.UserRepository;
import com.bookstore.backend.repository.VoucherRepository;
import com.bookstore.backend.repository.VoucherUsageRepository;
import com.bookstore.backend.utils.AdvancedFilter;
import jakarta.persistence.EntityNotFoundException;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;
import org.springframework.data.domain.Sort;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Voucher (mã giảm giá cho hóa đơn): thêm / sửa / tạm dừng, kiểm tra điều kiện khi khách áp mã, ghi
 * nhận lượt dùng khi đặt hàng và hoàn lượt khi hóa đơn bị hủy.
 */
@Service
public class VoucherService {

  public static final String SOLD_OUT = "SOLD_OUT";
  private static final DateTimeFormatter DAY = DateTimeFormatter.ofPattern("dd/MM/yyyy HH:mm");

  /** Kết quả kiểm tra mã: voucher hợp lệ và số tiền được giảm. */
  public record VoucherQuote(Voucher voucher, double discount) {}

  private final VoucherRepository voucherRepository;
  private final VoucherUsageRepository usageRepository;
  private final UserRepository userRepository;
  private final DataCacheRegistry cacheRegistry;
  private final ListCache<VoucherDTO> voucherCache;
  private final ListCache<VoucherUsageDTO> usageCache;
  private final AdvancedFilter<VoucherDTO> voucherFilter = buildFilter();

  public VoucherService(
      VoucherRepository voucherRepository,
      VoucherUsageRepository usageRepository,
      UserRepository userRepository,
      DataCacheRegistry cacheRegistry) {
    this.voucherRepository = voucherRepository;
    this.usageRepository = usageRepository;
    this.userRepository = userRepository;
    this.cacheRegistry = cacheRegistry;
    this.voucherCache =
        cacheRegistry.register(
            CacheNames.VOUCHERS,
            () ->
                voucherRepository.findAll(Sort.by("startAt").descending()).stream()
                    .map(VoucherService::toDTO)
                    .collect(Collectors.toList()));
    this.usageCache =
        cacheRegistry.register(
            CacheNames.VOUCHER_USAGES,
            () ->
                usageRepository.findAllByOrderByUsedAtDesc().stream()
                    .map(VoucherService::toUsageDTO)
                    .collect(Collectors.toList()));
  }

  // ===================================================== chuyển đổi

  private static VoucherDTO toDTO(Voucher v) {
    return VoucherDTO.builder()
        .id(v.getId())
        .code(v.getCode())
        .name(v.getName())
        .description(v.getDescription())
        .discountType(v.getDiscountType())
        .discountValue(v.getDiscountValue())
        .maxDiscount(v.getMaxDiscount())
        .minOrderValue(v.getMinOrderValue())
        .usageLimit(v.getUsageLimit())
        .usedCount(v.getUsedCount())
        .perUserLimit(v.getPerUserLimit())
        .startAt(v.getStartAt())
        .endAt(v.getEndAt())
        .status(v.getStatus())
        .createdByName(v.getCreatedBy() != null ? v.getCreatedBy().getFullname() : null)
        .createdAt(v.getCreatedAt())
        .build();
  }

  private static VoucherUsageDTO toUsageDTO(VoucherUsage u) {
    Order o = u.getOrder();
    return VoucherUsageDTO.builder()
        .id(u.getId())
        .voucherId(u.getVoucher().getId())
        .voucherCode(u.getVoucher().getCode())
        .orderId(o.getId())
        .orderCode(o.getOrderCode())
        .orderStatus(o.getStatus())
        .orderTotal(o.getTotal())
        .userId(u.getUser().getId())
        .customerName(u.getUser().getFullname())
        .customerEmail(u.getUser().getEmail())
        .discountAmount(u.getDiscountAmount())
        .usedAt(u.getUsedAt())
        .build();
  }

  protected LocalDateTime now() {
    return LocalDateTime.now();
  }

  private static String stateOf(VoucherDTO v, LocalDateTime now) {
    String state = PromotionService.stateOf(v.getStatus(), v.getStartAt(), v.getEndAt(), now);
    if (PromotionService.RUNNING.equals(state)
        && v.getUsedCount() != null
        && v.getUsedCount() >= v.getUsageLimit()) {
      return SOLD_OUT;
    }
    return state;
  }

  // ===================================================== danh sách (RAM)

  public List<VoucherDTO> getAll() {
    LocalDateTime now = now();
    Map<String, Double> discountByVoucher =
        usageCache.get().stream()
            .collect(
                Collectors.groupingBy(
                    VoucherUsageDTO::getVoucherId,
                    Collectors.summingDouble(
                        u -> u.getDiscountAmount() == null ? 0 : u.getDiscountAmount())));
    return voucherCache.get().stream()
        .map(
            v ->
                v.toBuilder()
                    .state(stateOf(v, now))
                    .remaining(Math.max(0, v.getUsageLimit() - v.getUsedCount()))
                    .totalDiscount(discountByVoucher.getOrDefault(v.getId(), 0.0))
                    .build())
        .collect(Collectors.toList());
  }

  public VoucherDTO getById(String id) {
    return getAll().stream()
        .filter(v -> v.getId().equals(id))
        .findFirst()
        .orElseThrow(() -> new EntityNotFoundException("Voucher không tìm thấy"));
  }

  /** Lịch sử dùng mã (mới nhất trước); voucherId = null để lấy tất cả. */
  public List<VoucherUsageDTO> getUsages(String voucherId) {
    return usageCache.get().stream()
        .filter(u -> voucherId == null || voucherId.equals(u.getVoucherId()))
        .toList();
  }

  /** Các mã khách đang dùng được (đang chạy, còn lượt, chưa dùng hết số lần của khách). */
  public List<VoucherDTO> getAvailable(String userId) {
    Map<String, Long> usedByUser =
        userId == null
            ? Map.of()
            : usageCache.get().stream()
                .filter(u -> userId.equals(u.getUserId()))
                .collect(
                    Collectors.groupingBy(VoucherUsageDTO::getVoucherId, Collectors.counting()));
    return getAll().stream()
        .filter(v -> PromotionService.RUNNING.equals(v.getState()))
        .filter(v -> usedByUser.getOrDefault(v.getId(), 0L) < v.getPerUserLimit())
        .toList();
  }

  private static AdvancedFilter<VoucherDTO> buildFilter() {
    return new AdvancedFilter<VoucherDTO>()
        .text("code", VoucherDTO::getCode)
        .text("name", VoucherDTO::getName)
        .text("discountType", VoucherDTO::getDiscountType)
        .text("state", VoucherDTO::getState)
        .number("status", VoucherDTO::getStatus)
        .number("discountValue", VoucherDTO::getDiscountValue)
        .number("minOrderValue", VoucherDTO::getMinOrderValue)
        .number("usageLimit", VoucherDTO::getUsageLimit)
        .number("usedCount", VoucherDTO::getUsedCount)
        .number("remaining", VoucherDTO::getRemaining)
        .number("totalDiscount", VoucherDTO::getTotalDiscount)
        .date("startAt", VoucherDTO::getStartAt)
        .date("endAt", VoucherDTO::getEndAt)
        .keyword(VoucherDTO::getCode, VoucherDTO::getName);
  }

  public SearchResponse<VoucherDTO> search(AdvancedSearchRequest request) {
    return voucherFilter.search(
        getAll(),
        request,
        "startAt",
        list -> {
          Map<String, Object> summary = new LinkedHashMap<>();
          summary.put("count", list.size());
          summary.put(
              "running",
              list.stream().filter(v -> PromotionService.RUNNING.equals(v.getState())).count());
          summary.put("usedCount", list.stream().mapToLong(VoucherDTO::getUsedCount).sum());
          summary.put(
              "totalDiscount", list.stream().mapToDouble(VoucherDTO::getTotalDiscount).sum());
          return summary;
        },
        voucherCache.getLoadedAt());
  }

  // ===================================================== áp mã khi đặt hàng

  /** Tiền giảm của voucher cho đơn có giá trị {@code amount}: theo % (có mức trần) hoặc cố định. */
  public static double computeDiscount(
      String type, Double value, Double maxDiscount, double amount) {
    double v = value == null ? 0 : value;
    double discount = "PERCENT".equals(type) ? Math.round(amount * v / 100) : v;
    if (maxDiscount != null && maxDiscount > 0) {
      discount = Math.min(discount, maxDiscount);
    }
    return Math.max(0, Math.min(discount, amount));
  }

  /**
   * Kiểm tra mã giảm giá cho đơn có giá trị {@code amount} (sau khuyến mãi sản phẩm). Không hợp lệ
   * thì ném {@link IllegalArgumentException} kèm lý do cụ thể.
   */
  public VoucherQuote validate(String code, String userId, double amount) {
    if (code == null || code.isBlank()) {
      throw new IllegalArgumentException("Hãy nhập mã giảm giá");
    }
    Voucher v =
        voucherRepository
            .findByCode(code.trim().toUpperCase())
            .orElseThrow(() -> new IllegalArgumentException("Mã giảm giá không tồn tại"));
    LocalDateTime now = now();
    if (v.getStatus() == null || v.getStatus() != 1) {
      throw new IllegalArgumentException("Mã giảm giá đang tạm dừng");
    }
    if (now.isBefore(v.getStartAt())) {
      throw new IllegalArgumentException(
          "Mã giảm giá chưa đến thời gian sử dụng (từ " + v.getStartAt().format(DAY) + ")");
    }
    if (now.isAfter(v.getEndAt())) {
      throw new IllegalArgumentException("Mã giảm giá đã hết hạn");
    }
    if (v.getUsedCount() >= v.getUsageLimit()) {
      throw new IllegalArgumentException("Mã giảm giá đã hết lượt sử dụng");
    }
    if (amount < v.getMinOrderValue()) {
      throw new IllegalArgumentException(
          String.format(
              "Đơn hàng chưa đạt giá trị tối thiểu %,.0fđ để dùng mã này", v.getMinOrderValue()));
    }
    if (userId != null) {
      long used = usageRepository.countByVoucher_IdAndUser_Id(v.getId(), userId);
      if (used >= v.getPerUserLimit()) {
        throw new IllegalArgumentException(
            "Bạn đã dùng mã này " + used + " lần (mỗi khách tối đa " + v.getPerUserLimit() + ")");
      }
    }
    return new VoucherQuote(
        v, computeDiscount(v.getDiscountType(), v.getDiscountValue(), v.getMaxDiscount(), amount));
  }

  /** Ghi nhận 1 lượt dùng cho hóa đơn vừa tạo (cùng transaction với việc tạo hóa đơn). */
  @Transactional
  public void recordUsage(Order order, Voucher voucher, double discount, User user) {
    if (voucherRepository.increaseUsage(voucher.getId()) == 0) {
      throw new IllegalStateException("Mã giảm giá vừa hết lượt sử dụng, vui lòng thử mã khác");
    }
    usageRepository.save(
        VoucherUsage.builder()
            .voucher(voucher)
            .order(order)
            .user(user)
            .discountAmount(discount)
            .usedAt(LocalDateTime.now())
            .build());
    cacheRegistry.invalidate(CacheNames.VOUCHERS, CacheNames.VOUCHER_USAGES);
  }

  /** Hoàn lượt dùng khi hóa đơn bị hủy hoặc đơn MoMo hết hạn bị xóa. */
  @Transactional
  public void release(String orderId) {
    usageRepository
        .findByOrder_Id(orderId)
        .ifPresent(
            usage -> {
              voucherRepository.decreaseUsage(usage.getVoucher().getId());
              usageRepository.delete(usage);
              cacheRegistry.invalidate(CacheNames.VOUCHERS, CacheNames.VOUCHER_USAGES);
            });
  }

  // ===================================================== thêm / sửa / tạm dừng / xóa

  private void validateInput(VoucherDTO dto, String currentId) {
    if (dto.getCode() == null || !dto.getCode().trim().matches("[A-Za-z0-9_-]{3,30}")) {
      throw new IllegalArgumentException(
          "Mã voucher gồm 3 - 30 ký tự chữ, số, dấu gạch (ví dụ SALE50K)");
    }
    if (dto.getName() == null || dto.getName().isBlank()) {
      throw new IllegalArgumentException("Tên voucher không được để trống");
    }
    if (!"PERCENT".equals(dto.getDiscountType()) && !"FIXED".equals(dto.getDiscountType())) {
      throw new IllegalArgumentException("Hình thức giảm phải là PERCENT (%) hoặc FIXED (số tiền)");
    }
    if (dto.getDiscountValue() == null || dto.getDiscountValue() <= 0) {
      throw new IllegalArgumentException("Mức giảm phải lớn hơn 0");
    }
    if ("PERCENT".equals(dto.getDiscountType()) && dto.getDiscountValue() > 100) {
      throw new IllegalArgumentException("Giảm theo % không được vượt quá 100%");
    }
    if (dto.getMinOrderValue() != null && dto.getMinOrderValue() < 0) {
      throw new IllegalArgumentException("Giá trị đơn tối thiểu không được âm");
    }
    if (dto.getUsageLimit() == null || dto.getUsageLimit() <= 0) {
      throw new IllegalArgumentException("Tổng số lượt dùng phải lớn hơn 0");
    }
    if (dto.getPerUserLimit() == null || dto.getPerUserLimit() <= 0) {
      throw new IllegalArgumentException("Số lần mỗi khách được dùng phải lớn hơn 0");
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
            ? voucherRepository.existsByCode(code)
            : voucherRepository.existsByCodeAndIdNot(code, currentId);
    if (duplicated) {
      throw new IllegalArgumentException("Mã voucher đã tồn tại");
    }
  }

  private static void apply(Voucher v, VoucherDTO dto) {
    v.setCode(dto.getCode().trim().toUpperCase());
    v.setName(dto.getName().trim());
    v.setDescription(
        dto.getDescription() == null || dto.getDescription().isBlank()
            ? null
            : dto.getDescription().trim());
    v.setDiscountType(dto.getDiscountType());
    v.setDiscountValue(dto.getDiscountValue());
    v.setMaxDiscount(
        dto.getMaxDiscount() == null || dto.getMaxDiscount() == 0 ? null : dto.getMaxDiscount());
    v.setMinOrderValue(dto.getMinOrderValue() == null ? 0 : dto.getMinOrderValue());
    v.setUsageLimit(dto.getUsageLimit());
    v.setPerUserLimit(dto.getPerUserLimit());
    v.setStartAt(dto.getStartAt());
    v.setEndAt(dto.getEndAt());
    if (dto.getStatus() != null) {
      v.setStatus(dto.getStatus());
    }
  }

  @Transactional
  public VoucherDTO create(VoucherDTO dto, String staffId) {
    validateInput(dto, null);
    Voucher voucher = new Voucher();
    apply(voucher, dto);
    voucher.setUsedCount(0);
    voucher.setCreatedAt(LocalDateTime.now());
    if (staffId != null) {
      voucher.setCreatedBy(userRepository.findById(staffId).orElse(null));
    }
    Voucher saved = voucherRepository.save(voucher);
    cacheRegistry.invalidate(CacheNames.VOUCHERS);
    return toDTO(saved);
  }

  @Transactional
  public VoucherDTO update(String id, VoucherDTO dto) {
    Voucher voucher =
        voucherRepository
            .findById(id)
            .orElseThrow(() -> new EntityNotFoundException("Voucher không tìm thấy"));
    validateInput(dto, id);
    if (dto.getUsageLimit() < voucher.getUsedCount()) {
      throw new IllegalArgumentException(
          "Tổng lượt dùng không được nhỏ hơn số lượt đã dùng (" + voucher.getUsedCount() + ")");
    }
    apply(voucher, dto);
    Voucher saved = voucherRepository.save(voucher);
    cacheRegistry.invalidate(CacheNames.VOUCHERS, CacheNames.VOUCHER_USAGES, CacheNames.ORDERS);
    return toDTO(saved);
  }

  @Transactional
  public VoucherDTO updateStatus(String id, Integer status) {
    if (status == null || (status != 0 && status != 1)) {
      throw new IllegalArgumentException("Trạng thái chỉ nhận 1 (bật) hoặc 0 (tạm dừng)");
    }
    Voucher voucher =
        voucherRepository
            .findById(id)
            .orElseThrow(() -> new EntityNotFoundException("Voucher không tìm thấy"));
    voucher.setStatus(status);
    Voucher saved = voucherRepository.save(voucher);
    cacheRegistry.invalidate(CacheNames.VOUCHERS);
    return toDTO(saved);
  }

  @Transactional
  public void delete(String id) {
    if (!voucherRepository.existsById(id)) {
      throw new EntityNotFoundException("Voucher không tìm thấy");
    }
    if (usageRepository.existsByVoucher_Id(id)) {
      throw new IllegalStateException(
          "Voucher đã được khách sử dụng nên không thể xóa, hãy chuyển sang tạm dừng");
    }
    voucherRepository.deleteById(id);
    cacheRegistry.invalidate(CacheNames.VOUCHERS);
  }
}
