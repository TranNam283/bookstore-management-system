package com.bookstore.backend.service;

import com.bookstore.backend.cache.CacheNames;
import com.bookstore.backend.cache.DataCacheRegistry;
import com.bookstore.backend.cache.ListCache;
import com.bookstore.backend.dto.PromotionDTO;
import com.bookstore.backend.dto.search.AdvancedSearchRequest;
import com.bookstore.backend.dto.search.SearchResponse;
import com.bookstore.backend.entities.Book;
import com.bookstore.backend.entities.Category;
import com.bookstore.backend.entities.Promotion;
import com.bookstore.backend.entities.User;
import com.bookstore.backend.repository.BookRepository;
import com.bookstore.backend.repository.CategoryRepository;
import com.bookstore.backend.repository.OrderDetailRepository;
import com.bookstore.backend.repository.OrderRepository;
import com.bookstore.backend.repository.PromotionRepository;
import com.bookstore.backend.repository.UserRepository;
import com.bookstore.backend.utils.AdvancedFilter;
import jakarta.persistence.EntityNotFoundException;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Function;
import java.util.stream.Collectors;
import org.springframework.data.domain.Sort;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Chương trình khuyến mãi: thêm / sửa / tạm dừng, danh sách cache trên RAM, và tính mức giảm giá
 * của từng cuốn sách tại thời điểm hiện tại.
 *
 * <p>Quy tắc giá: giảm / cuốn = mức lớn nhất giữa giảm giá riêng của sách ({@code book.discount})
 * và các chương trình đang chạy áp cho sách đó; không vượt quá giá sách.
 */
@Service
public class PromotionService {

  public static final String RUNNING = "RUNNING";
  public static final String UPCOMING = "UPCOMING";
  public static final String ENDED = "ENDED";
  public static final String PAUSED = "PAUSED";

  /** Kết quả tính giảm giá cho 1 cuốn: số tiền giảm và chương trình áp dụng (nếu có). */
  public record AppliedDiscount(double discount, String promotionId, String promotionName) {
    public static AppliedDiscount none(double ownDiscount) {
      return new AppliedDiscount(ownDiscount, null, null);
    }
  }

  private final PromotionRepository promotionRepository;
  private final CategoryRepository categoryRepository;
  private final BookRepository bookRepository;
  private final OrderDetailRepository orderDetailRepository;
  private final OrderRepository orderRepository;
  private final UserRepository userRepository;
  private final DataCacheRegistry cacheRegistry;
  private final ListCache<PromotionDTO> promotionCache;
  private final AdvancedFilter<PromotionDTO> promotionFilter = buildFilter();

  public PromotionService(
      PromotionRepository promotionRepository,
      CategoryRepository categoryRepository,
      BookRepository bookRepository,
      OrderDetailRepository orderDetailRepository,
      OrderRepository orderRepository,
      UserRepository userRepository,
      DataCacheRegistry cacheRegistry) {
    this.promotionRepository = promotionRepository;
    this.categoryRepository = categoryRepository;
    this.bookRepository = bookRepository;
    this.orderDetailRepository = orderDetailRepository;
    this.orderRepository = orderRepository;
    this.userRepository = userRepository;
    this.cacheRegistry = cacheRegistry;
    this.promotionCache =
        cacheRegistry.register(CacheNames.PROMOTIONS, this::loadPromotionsFromDatabase);
  }

  // ===================================================== cache & danh sách

  private List<PromotionDTO> loadPromotionsFromDatabase() {
    return promotionRepository.findAll(Sort.by("startAt").descending()).stream()
        .map(PromotionService::toDTO)
        .collect(Collectors.toList());
  }

  private static PromotionDTO toDTO(Promotion p) {
    return PromotionDTO.builder()
        .id(p.getId())
        .code(p.getCode())
        .name(p.getName())
        .description(p.getDescription())
        .discountType(p.getDiscountType())
        .discountValue(p.getDiscountValue())
        .maxDiscount(p.getMaxDiscount())
        .minOrderValue(p.getMinOrderValue() == null ? 0 : p.getMinOrderValue())
        .scope(p.getScope())
        .startAt(p.getStartAt())
        .endAt(p.getEndAt())
        .status(p.getStatus())
        .categoryIds(p.getCategories().stream().map(Category::getId).toList())
        .categoryNames(p.getCategories().stream().map(c -> c.getName().trim()).toList())
        .bookIds(p.getBooks().stream().map(Book::getId).toList())
        .bookTitles(p.getBooks().stream().map(Book::getTitle).toList())
        .createdByName(p.getCreatedBy() != null ? p.getCreatedBy().getFullname() : null)
        .createdAt(p.getCreatedAt())
        .build();
  }

  protected LocalDateTime now() {
    return LocalDateTime.now();
  }

  /** Trạng thái theo thời điểm: đã kết thúc / tạm dừng / sắp diễn ra / đang chạy. */
  public static String stateOf(
      Integer status, LocalDateTime start, LocalDateTime end, LocalDateTime now) {
    if (end != null && now.isAfter(end)) {
      return ENDED;
    }
    if (status == null || status != 1) {
      return PAUSED;
    }
    if (start != null && now.isBefore(start)) {
      return UPCOMING;
    }
    return RUNNING;
  }

  /** Danh sách chương trình (từ RAM), kèm trạng thái tính tại thời điểm gọi. */
  public List<PromotionDTO> getAll() {
    LocalDateTime now = now();
    return promotionCache.get().stream()
        .map(
            p ->
                p.toBuilder()
                    .state(stateOf(p.getStatus(), p.getStartAt(), p.getEndAt(), now))
                    .build())
        .collect(Collectors.toList());
  }

  public PromotionDTO getById(String id) {
    return getAll().stream()
        .filter(p -> p.getId().equals(id))
        .findFirst()
        .orElseThrow(() -> new EntityNotFoundException("Chương trình khuyến mãi không tìm thấy"));
  }

  /** Các chương trình đang chạy (trang khách hàng hiển thị nhãn khuyến mãi). */
  public List<PromotionDTO> getRunning() {
    return getAll().stream().filter(p -> RUNNING.equals(p.getState())).toList();
  }

  // ===================================================== tính giá

  /** Khuyến mãi theo hóa đơn (giảm trên cả đơn) hay theo sản phẩm (giảm / cuốn). */
  public static boolean isOrderScope(PromotionDTO p) {
    return Promotion.SCOPE_ORDER.equals(p.getScope());
  }

  /** Chương trình có áp dụng cho cuốn sách này không (theo phạm vi ALL / CATEGORY / BOOK). */
  public static boolean appliesTo(PromotionDTO p, String bookId, String categoryId) {
    return switch (p.getScope() == null ? Promotion.SCOPE_ALL : p.getScope()) {
      case Promotion.SCOPE_ORDER -> false;
      case Promotion.SCOPE_CATEGORY ->
          categoryId != null && p.getCategoryIds().contains(categoryId);
      case Promotion.SCOPE_BOOK -> bookId != null && p.getBookIds().contains(bookId);
      default -> true;
    };
  }

  /** Tiền giảm / cuốn của một chương trình: theo % (có mức trần) hoặc số tiền cố định. */
  public static double unitDiscount(PromotionDTO p, double price) {
    double value = p.getDiscountValue() == null ? 0 : p.getDiscountValue();
    double discount =
        Promotion.PERCENT.equals(p.getDiscountType()) ? Math.round(price * value / 100) : value;
    if (p.getMaxDiscount() != null && p.getMaxDiscount() > 0) {
      discount = Math.min(discount, p.getMaxDiscount());
    }
    return Math.max(0, Math.min(discount, price));
  }

  /**
   * Giảm giá hiện hành của 1 cuốn sách: so sánh giảm giá riêng của sách với từng chương trình đang
   * chạy, lấy mức có lợi nhất cho khách.
   */
  public AppliedDiscount discountFor(
      String bookId, String categoryId, double price, double ownDiscount) {
    double own = Math.max(0, Math.min(ownDiscount, price));
    AppliedDiscount best = AppliedDiscount.none(own);
    for (PromotionDTO p : getRunning()) {
      if (!appliesTo(p, bookId, categoryId)) {
        continue;
      }
      double discount = unitDiscount(p, price);
      if (discount > best.discount()) {
        best = new AppliedDiscount(discount, p.getId(), p.getName());
      }
    }
    return best;
  }

  public AppliedDiscount discountFor(Book book) {
    return discountFor(
        book.getId(),
        book.getCategory() != null ? book.getCategory().getId() : null,
        book.getPrice() == null ? 0 : book.getPrice(),
        book.getDiscount() == null ? 0 : book.getDiscount());
  }

  /**
   * Khuyến mãi theo hóa đơn có lợi nhất cho đơn có giá trị {@code amount} (sau khuyến mãi sản
   * phẩm): trong các chương trình đang chạy mà đơn đạt mức tối thiểu, lấy mức giảm lớn nhất.
   */
  public AppliedDiscount orderDiscountFor(double amount) {
    AppliedDiscount best = AppliedDiscount.none(0);
    for (PromotionDTO p : getRunning()) {
      if (!isOrderScope(p) || amount < (p.getMinOrderValue() == null ? 0 : p.getMinOrderValue())) {
        continue;
      }
      double discount = unitDiscount(p, amount);
      if (discount > best.discount()) {
        best = new AppliedDiscount(discount, p.getId(), p.getName());
      }
    }
    return best;
  }

  /** Tham chiếu entity để gắn vào dòng hóa đơn (không truy vấn thêm). */
  public Promotion getReference(String id) {
    return id == null ? null : promotionRepository.getReferenceById(id);
  }

  // ===================================================== tìm kiếm nâng cao

  private static AdvancedFilter<PromotionDTO> buildFilter() {
    return new AdvancedFilter<PromotionDTO>()
        .text("code", PromotionDTO::getCode)
        .text("name", PromotionDTO::getName)
        .text("discountType", PromotionDTO::getDiscountType)
        .text("scope", PromotionDTO::getScope)
        .text("state", PromotionDTO::getState)
        .text("category", PromotionDTO::getCategoryNames)
        .text("book", PromotionDTO::getBookTitles)
        .number("status", PromotionDTO::getStatus)
        .number("discountValue", PromotionDTO::getDiscountValue)
        .number("minOrderValue", PromotionDTO::getMinOrderValue)
        .number("orderCount", PromotionDTO::getOrderCount)
        .number("quantity", PromotionDTO::getQuantity)
        .number("discountTotal", PromotionDTO::getDiscountTotal)
        .number("revenue", PromotionDTO::getRevenue)
        .date("startAt", PromotionDTO::getStartAt)
        .date("endAt", PromotionDTO::getEndAt)
        .keyword(PromotionDTO::getCode, PromotionDTO::getName);
  }

  /**
   * Tìm kiếm trên danh sách RAM. {@code effects}: hiệu quả từng chương trình (số đơn, số cuốn, tiền
   * giảm, doanh thu) do thống kê tính từ cache hóa đơn.
   */
  public SearchResponse<PromotionDTO> search(
      AdvancedSearchRequest request, Map<String, PromotionDTO> effects) {
    List<PromotionDTO> list = getAll().stream().map(p -> withEffect(p, effects)).toList();
    return promotionFilter.search(
        list, request, "startAt", PromotionService::summarize, promotionCache.getLoadedAt());
  }

  public static PromotionDTO withEffect(PromotionDTO p, Map<String, PromotionDTO> effects) {
    PromotionDTO e = effects == null ? null : effects.get(p.getId());
    if (e == null) {
      return p;
    }
    p.setOrderCount(e.getOrderCount());
    p.setQuantity(e.getQuantity());
    p.setDiscountTotal(e.getDiscountTotal());
    p.setRevenue(e.getRevenue());
    return p;
  }

  private static Map<String, Object> summarize(List<PromotionDTO> list) {
    Map<String, Long> byState =
        list.stream().collect(Collectors.groupingBy(PromotionDTO::getState, Collectors.counting()));
    Map<String, Object> summary = new LinkedHashMap<>();
    summary.put("count", list.size());
    summary.put("running", byState.getOrDefault(RUNNING, 0L));
    summary.put("upcoming", byState.getOrDefault(UPCOMING, 0L));
    summary.put("ended", byState.getOrDefault(ENDED, 0L));
    summary.put("paused", byState.getOrDefault(PAUSED, 0L));
    summary.put("orderCount", list.stream().mapToLong(PromotionDTO::getOrderCount).sum());
    summary.put("discountTotal", list.stream().mapToDouble(PromotionDTO::getDiscountTotal).sum());
    summary.put("revenue", list.stream().mapToDouble(PromotionDTO::getRevenue).sum());
    return summary;
  }

  // ===================================================== thêm / sửa / tạm dừng / xóa

  private void validate(PromotionDTO dto, String currentId) {
    if (dto.getCode() == null || !dto.getCode().trim().matches("[A-Za-z0-9_-]{3,30}")) {
      throw new IllegalArgumentException(
          "Mã chương trình gồm 3 - 30 ký tự chữ, số, dấu gạch (ví dụ KM-TET2027)");
    }
    if (dto.getName() == null || dto.getName().isBlank()) {
      throw new IllegalArgumentException("Tên chương trình không được để trống");
    }
    if (!Promotion.PERCENT.equals(dto.getDiscountType())
        && !Promotion.FIXED.equals(dto.getDiscountType())) {
      throw new IllegalArgumentException("Hình thức giảm phải là PERCENT (%) hoặc FIXED (số tiền)");
    }
    if (dto.getDiscountValue() == null || dto.getDiscountValue() <= 0) {
      throw new IllegalArgumentException("Mức giảm phải lớn hơn 0");
    }
    if (Promotion.PERCENT.equals(dto.getDiscountType()) && dto.getDiscountValue() > 100) {
      throw new IllegalArgumentException("Giảm theo % không được vượt quá 100%");
    }
    if (dto.getMaxDiscount() != null && dto.getMaxDiscount() < 0) {
      throw new IllegalArgumentException("Mức giảm tối đa không được âm");
    }
    if (dto.getStartAt() == null || dto.getEndAt() == null) {
      throw new IllegalArgumentException("Phải chọn thời gian bắt đầu và kết thúc");
    }
    if (!dto.getEndAt().isAfter(dto.getStartAt())) {
      throw new IllegalArgumentException("Thời gian kết thúc phải sau thời gian bắt đầu");
    }
    String scope = dto.getScope() == null ? Promotion.SCOPE_ALL : dto.getScope();
    if (!Set.of(
            Promotion.SCOPE_ALL,
            Promotion.SCOPE_CATEGORY,
            Promotion.SCOPE_BOOK,
            Promotion.SCOPE_ORDER)
        .contains(scope)) {
      throw new IllegalArgumentException("Phạm vi áp dụng không hợp lệ");
    }
    if (Promotion.SCOPE_ORDER.equals(scope)
        && (dto.getMinOrderValue() == null || dto.getMinOrderValue() < 0)) {
      throw new IllegalArgumentException("Giá trị đơn tối thiểu không được để trống hoặc âm");
    }
    if (Promotion.SCOPE_ORDER.equals(scope)
        && Promotion.FIXED.equals(dto.getDiscountType())
        && dto.getDiscountValue() >= dto.getMinOrderValue()) {
      throw new IllegalArgumentException("Số tiền giảm phải nhỏ hơn giá trị đơn tối thiểu");
    }
    if (Promotion.SCOPE_CATEGORY.equals(scope)
        && (dto.getCategoryIds() == null || dto.getCategoryIds().isEmpty())) {
      throw new IllegalArgumentException("Hãy chọn ít nhất 1 thể loại được khuyến mãi");
    }
    if (Promotion.SCOPE_BOOK.equals(scope)
        && (dto.getBookIds() == null || dto.getBookIds().isEmpty())) {
      throw new IllegalArgumentException("Hãy chọn ít nhất 1 cuốn sách được khuyến mãi");
    }
    String code = dto.getCode().trim().toUpperCase();
    boolean duplicated =
        currentId == null
            ? promotionRepository.existsByCode(code)
            : promotionRepository.existsByCodeAndIdNot(code, currentId);
    if (duplicated) {
      throw new IllegalArgumentException("Mã chương trình đã tồn tại");
    }
  }

  private void apply(Promotion p, PromotionDTO dto) {
    String scope = dto.getScope() == null ? Promotion.SCOPE_ALL : dto.getScope();
    p.setCode(dto.getCode().trim().toUpperCase());
    p.setName(dto.getName().trim());
    p.setDescription(
        dto.getDescription() == null || dto.getDescription().isBlank()
            ? null
            : dto.getDescription().trim());
    p.setDiscountType(dto.getDiscountType());
    p.setDiscountValue(dto.getDiscountValue());
    p.setMaxDiscount(
        dto.getMaxDiscount() == null || dto.getMaxDiscount() == 0 ? null : dto.getMaxDiscount());
    p.setScope(scope);
    p.setMinOrderValue(Promotion.SCOPE_ORDER.equals(scope) ? dto.getMinOrderValue() : 0.0);
    p.setStartAt(dto.getStartAt());
    p.setEndAt(dto.getEndAt());
    if (dto.getStatus() != null) {
      p.setStatus(dto.getStatus());
    }
    p.setCategories(
        Promotion.SCOPE_CATEGORY.equals(scope)
            ? new ArrayList<>(categoryRepository.findAllById(dto.getCategoryIds()))
            : new ArrayList<>());
    p.setBooks(
        Promotion.SCOPE_BOOK.equals(scope)
            ? new ArrayList<>(bookRepository.findAllById(dto.getBookIds()))
            : new ArrayList<>());
  }

  private void invalidate() {
    // giá khuyến mãi hiển thị ở sách / giỏ hàng tính lại từ danh sách chương trình mới
    cacheRegistry.invalidate(CacheNames.PROMOTIONS);
  }

  @Transactional
  public PromotionDTO create(PromotionDTO dto, String staffId) {
    validate(dto, null);
    Promotion promotion = new Promotion();
    apply(promotion, dto);
    promotion.setCreatedAt(LocalDateTime.now());
    if (staffId != null) {
      User staff = userRepository.findById(staffId).orElse(null);
      promotion.setCreatedBy(staff);
    }
    Promotion saved = promotionRepository.save(promotion);
    invalidate();
    return toDTO(saved);
  }

  @Transactional
  public PromotionDTO update(String id, PromotionDTO dto) {
    Promotion promotion =
        promotionRepository
            .findById(id)
            .orElseThrow(
                () -> new EntityNotFoundException("Chương trình khuyến mãi không tìm thấy"));
    validate(dto, id);
    boolean wasOrder = Promotion.SCOPE_ORDER.equals(promotion.getScope());
    if (wasOrder != Promotion.SCOPE_ORDER.equals(dto.getScope())) {
      throw new IllegalArgumentException(
          "Không thể đổi giữa khuyến mãi theo hóa đơn và khuyến mãi theo sản phẩm");
    }
    apply(promotion, dto);
    Promotion saved = promotionRepository.save(promotion);
    // tên chương trình hiển thị trên dòng hóa đơn
    cacheRegistry.invalidate(CacheNames.PROMOTIONS, CacheNames.ORDERS);
    return toDTO(saved);
  }

  @Transactional
  public PromotionDTO updateStatus(String id, Integer status) {
    if (status == null || (status != 0 && status != 1)) {
      throw new IllegalArgumentException("Trạng thái chỉ nhận 1 (bật) hoặc 0 (tạm dừng)");
    }
    Promotion promotion =
        promotionRepository
            .findById(id)
            .orElseThrow(
                () -> new EntityNotFoundException("Chương trình khuyến mãi không tìm thấy"));
    promotion.setStatus(status);
    Promotion saved = promotionRepository.save(promotion);
    invalidate();
    return toDTO(saved);
  }

  @Transactional
  public void delete(String id) {
    if (!promotionRepository.existsById(id)) {
      throw new EntityNotFoundException("Chương trình khuyến mãi không tìm thấy");
    }
    if (orderDetailRepository.existsByPromotion_Id(id)
        || orderRepository.existsByOrderPromotion_Id(id)) {
      throw new IllegalStateException(
          "Chương trình đã được áp dụng cho hóa đơn nên không thể xóa, hãy chuyển sang tạm dừng");
    }
    promotionRepository.deleteById(id);
    invalidate();
  }

  /** Gom các chương trình theo id (tiện tra cứu). */
  public Map<String, PromotionDTO> byId() {
    return getAll().stream()
        .collect(Collectors.toMap(PromotionDTO::getId, Function.identity(), (a, b) -> a));
  }
}
