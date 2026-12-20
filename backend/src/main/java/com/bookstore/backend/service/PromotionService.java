package com.bookstore.backend.service;

import com.bookstore.backend.cache.CacheNames;
import com.bookstore.backend.cache.DataCacheRegistry;
import com.bookstore.backend.cache.ListCache;
import com.bookstore.backend.dto.PromotionDTO;
import com.bookstore.backend.entities.Book;
import com.bookstore.backend.entities.Category;
import com.bookstore.backend.entities.Promotion;
import com.bookstore.backend.entities.PromotionProgram;
import com.bookstore.backend.entities.User;
import com.bookstore.backend.repository.BookRepository;
import com.bookstore.backend.repository.CategoryRepository;
import com.bookstore.backend.repository.OrderDetailRepository;
import com.bookstore.backend.repository.OrderRepository;
import com.bookstore.backend.repository.PromotionProgramRepository;
import com.bookstore.backend.repository.PromotionRepository;
import com.bookstore.backend.repository.UserRepository;
import jakarta.persistence.EntityNotFoundException;
import java.text.DecimalFormat;
import java.text.DecimalFormatSymbols;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.stream.Collectors;
import org.springframework.data.domain.Sort;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Quy tắc giảm giá của chương trình khuyến mãi (theo sản phẩm / theo hóa đơn): thêm / sửa / xóa,
 * danh sách cache trên RAM, và tính mức giảm giá tại thời điểm hiện tại.
 *
 * <p>Quy tắc giá: giảm / cuốn = mức lớn nhất giữa giảm giá riêng của sách ({@code book.discount})
 * và các quy tắc của chương trình đang chạy áp cho sách đó; không vượt quá giá sách.
 */
@Service
public class PromotionService {

  public static final String RUNNING = "RUNNING";
  public static final String UPCOMING = "UPCOMING";
  public static final String ENDED = "ENDED";
  public static final String PAUSED = "PAUSED";

  private static final Locale VI = Locale.forLanguageTag("vi-VN");

  /** Kết quả tính giảm giá: số tiền giảm, quy tắc áp dụng và tên hiển thị trên hóa đơn (nếu có). */
  public record AppliedDiscount(double discount, String promotionId, String promotionName) {
    public static AppliedDiscount none(double ownDiscount) {
      return new AppliedDiscount(ownDiscount, null, null);
    }
  }

  private final PromotionRepository promotionRepository;
  private final PromotionProgramRepository programRepository;
  private final CategoryRepository categoryRepository;
  private final BookRepository bookRepository;
  private final OrderDetailRepository orderDetailRepository;
  private final OrderRepository orderRepository;
  private final UserRepository userRepository;
  private final DataCacheRegistry cacheRegistry;
  private final ListCache<PromotionDTO> promotionCache;

  public PromotionService(
      PromotionRepository promotionRepository,
      PromotionProgramRepository programRepository,
      CategoryRepository categoryRepository,
      BookRepository bookRepository,
      OrderDetailRepository orderDetailRepository,
      OrderRepository orderRepository,
      UserRepository userRepository,
      DataCacheRegistry cacheRegistry) {
    this.promotionRepository = promotionRepository;
    this.programRepository = programRepository;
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
    return promotionRepository
        .findAll(Sort.by("program.startAt").descending().and(Sort.by("createdAt")))
        .stream()
        .map(PromotionService::toDTO)
        .collect(Collectors.toList());
  }

  private static PromotionDTO toDTO(Promotion p) {
    PromotionProgram program = p.getProgram();
    List<String> categoryNames = p.getCategories().stream().map(c -> c.getName().trim()).toList();
    return PromotionDTO.builder()
        .id(p.getId())
        .programId(program.getId())
        .programCode(program.getCode())
        .programName(program.getName())
        .label(describe(p, categoryNames))
        .discountType(p.getDiscountType())
        .discountValue(p.getDiscountValue())
        .maxDiscount(p.getMaxDiscount())
        .minOrderValue(p.getMinOrderValue() == null ? 0 : p.getMinOrderValue())
        .scope(p.getScope())
        .startAt(program.getStartAt())
        .endAt(program.getEndAt())
        .status(program.getStatus())
        .categoryIds(p.getCategories().stream().map(Category::getId).toList())
        .categoryNames(categoryNames)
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

  /** Tất cả quy tắc (từ RAM), kèm trạng thái chương trình tính tại thời điểm gọi. */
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

  /** Các quy tắc của một chương trình. */
  public List<PromotionDTO> getByProgram(String programId) {
    return getAll().stream().filter(p -> programId.equals(p.getProgramId())).toList();
  }

  /** Các quy tắc thuộc chương trình đang chạy (trang khách hàng hiện gợi ý khuyến mãi). */
  public List<PromotionDTO> getRunning() {
    return getAll().stream().filter(p -> RUNNING.equals(p.getState())).toList();
  }

  // ===================================================== mô tả quy tắc

  private static String money(double value) {
    return String.format(VI, "%,.0fđ", value);
  }

  private static String amountText(String type, Double value, Double max) {
    double v = value == null ? 0 : value;
    if (!Promotion.PERCENT.equals(type)) {
      return money(v);
    }
    String percent = new DecimalFormat("#.##", DecimalFormatSymbols.getInstance(VI)).format(v);
    return percent + "%" + (max != null && max > 0 ? " (tối đa " + money(max) + ")" : "");
  }

  /**
   * Mô tả ngắn một quy tắc, ví dụ "Đơn từ 300.000đ giảm 20.000đ" hoặc "Giảm 20% (tối đa 50.000đ) /
   * cuốn - thể loại Tiểu thuyết".
   */
  public static String describe(Promotion p, List<String> categoryNames) {
    String amount = amountText(p.getDiscountType(), p.getDiscountValue(), p.getMaxDiscount());
    String scope = p.getScope() == null ? Promotion.SCOPE_ALL : p.getScope();
    if (Promotion.SCOPE_ORDER.equals(scope)) {
      double min = p.getMinOrderValue() == null ? 0 : p.getMinOrderValue();
      return "Đơn từ " + money(min) + " giảm " + amount;
    }
    String target =
        switch (scope) {
          case Promotion.SCOPE_CATEGORY -> "thể loại " + String.join(", ", categoryNames);
          case Promotion.SCOPE_BOOK -> p.getBooks().size() + " sách chỉ định";
          default -> "mọi sách";
        };
    return "Giảm " + amount + " / cuốn - " + target;
  }

  /**
   * Tên hiển thị trên hóa đơn: tên chương trình; giảm theo hóa đơn thì thêm mô tả mức giảm, ví dụ
   * "Giáng sinh an lành - Đơn từ 300.000đ giảm 20.000đ".
   */
  public static String displayName(Promotion p) {
    if (p == null || p.getProgram() == null) {
      return null;
    }
    if (!Promotion.SCOPE_ORDER.equals(p.getScope())) {
      return p.getProgram().getName();
    }
    return p.getProgram().getName() + " - " + describe(p, List.of());
  }

  // ===================================================== tính giá

  /** Giảm theo hóa đơn (giảm trên cả đơn) hay theo sản phẩm (giảm / cuốn). */
  public static boolean isOrderScope(PromotionDTO p) {
    return Promotion.SCOPE_ORDER.equals(p.getScope());
  }

  /** Quy tắc có áp dụng cho cuốn sách này không (theo phạm vi ALL / CATEGORY / BOOK). */
  public static boolean appliesTo(PromotionDTO p, String bookId, String categoryId) {
    return switch (p.getScope() == null ? Promotion.SCOPE_ALL : p.getScope()) {
      case Promotion.SCOPE_ORDER -> false;
      case Promotion.SCOPE_CATEGORY ->
          categoryId != null && p.getCategoryIds().contains(categoryId);
      case Promotion.SCOPE_BOOK -> bookId != null && p.getBookIds().contains(bookId);
      default -> true;
    };
  }

  /** Tiền giảm của một quy tắc: theo % (có mức trần) hoặc số tiền cố định, không vượt giá. */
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
   * Giảm giá hiện hành của 1 cuốn sách: so sánh giảm giá riêng của sách với từng quy tắc giảm theo
   * sản phẩm của các chương trình đang chạy, lấy mức có lợi nhất cho khách.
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
        best = new AppliedDiscount(discount, p.getId(), p.getProgramName());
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
   * Giảm theo hóa đơn có lợi nhất cho đơn có giá trị {@code amount} (sau giảm theo sản phẩm): trong
   * các mức của chương trình đang chạy mà đơn đạt mức tối thiểu, lấy mức giảm lớn nhất.
   */
  public AppliedDiscount orderDiscountFor(double amount) {
    AppliedDiscount best = AppliedDiscount.none(0);
    for (PromotionDTO p : getRunning()) {
      if (!isOrderScope(p) || amount < (p.getMinOrderValue() == null ? 0 : p.getMinOrderValue())) {
        continue;
      }
      double discount = unitDiscount(p, amount);
      if (discount > best.discount()) {
        best = new AppliedDiscount(discount, p.getId(), p.getProgramName() + " - " + p.getLabel());
      }
    }
    return best;
  }

  /** Tham chiếu entity để gắn vào dòng hóa đơn (không truy vấn thêm). */
  public Promotion getReference(String id) {
    return id == null ? null : promotionRepository.getReferenceById(id);
  }

  // ===================================================== thêm / sửa / xóa quy tắc

  private static void validate(PromotionDTO dto) {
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
  }

  private void apply(Promotion p, PromotionDTO dto) {
    String scope = dto.getScope() == null ? Promotion.SCOPE_ALL : dto.getScope();
    p.setDiscountType(dto.getDiscountType());
    p.setDiscountValue(dto.getDiscountValue());
    p.setMaxDiscount(
        dto.getMaxDiscount() == null || dto.getMaxDiscount() == 0 ? null : dto.getMaxDiscount());
    p.setScope(scope);
    p.setMinOrderValue(Promotion.SCOPE_ORDER.equals(scope) ? dto.getMinOrderValue() : 0.0);
    p.setCategories(
        Promotion.SCOPE_CATEGORY.equals(scope)
            ? new ArrayList<>(categoryRepository.findAllById(dto.getCategoryIds()))
            : new ArrayList<>());
    p.setBooks(
        Promotion.SCOPE_BOOK.equals(scope)
            ? new ArrayList<>(bookRepository.findAllById(dto.getBookIds()))
            : new ArrayList<>());
  }

  /** Thêm quy tắc giảm (theo sản phẩm hoặc theo hóa đơn) vào chương trình {@code programId}. */
  @Transactional
  public PromotionDTO create(PromotionDTO dto, String staffId) {
    if (dto.getProgramId() == null || dto.getProgramId().isBlank()) {
      throw new IllegalArgumentException("Hãy chọn chương trình khuyến mãi");
    }
    validate(dto);
    PromotionProgram program =
        programRepository
            .findById(dto.getProgramId())
            .orElseThrow(
                () -> new EntityNotFoundException("Chương trình khuyến mãi không tìm thấy"));
    Promotion promotion = new Promotion();
    promotion.setProgram(program);
    apply(promotion, dto);
    promotion.setCreatedAt(LocalDateTime.now());
    if (staffId != null) {
      User staff = userRepository.findById(staffId).orElse(null);
      promotion.setCreatedBy(staff);
    }
    Promotion saved = promotionRepository.save(promotion);
    // giá khuyến mãi hiển thị ở sách / giỏ hàng tính lại từ danh sách quy tắc mới
    cacheRegistry.invalidate(CacheNames.PROMOTIONS);
    return toDTO(saved);
  }

  @Transactional
  public PromotionDTO update(String id, PromotionDTO dto) {
    Promotion promotion =
        promotionRepository
            .findById(id)
            .orElseThrow(() -> new EntityNotFoundException("Quy tắc khuyến mãi không tìm thấy"));
    validate(dto);
    boolean wasOrder = Promotion.SCOPE_ORDER.equals(promotion.getScope());
    if (wasOrder != Promotion.SCOPE_ORDER.equals(dto.getScope())) {
      throw new IllegalArgumentException(
          "Không thể đổi giữa giảm theo hóa đơn và giảm theo sản phẩm");
    }
    apply(promotion, dto);
    Promotion saved = promotionRepository.save(promotion);
    // mô tả mức giảm hiển thị trên hóa đơn
    cacheRegistry.invalidate(CacheNames.PROMOTIONS, CacheNames.ORDERS);
    return toDTO(saved);
  }

  @Transactional
  public void delete(String id) {
    if (!promotionRepository.existsById(id)) {
      throw new EntityNotFoundException("Quy tắc khuyến mãi không tìm thấy");
    }
    if (orderDetailRepository.existsByPromotion_Id(id)
        || orderRepository.existsByOrderPromotion_Id(id)) {
      throw new IllegalStateException(
          "Quy tắc đã được áp dụng cho hóa đơn nên không thể xóa, hãy tạm dừng chương trình");
    }
    promotionRepository.deleteById(id);
    cacheRegistry.invalidate(CacheNames.PROMOTIONS);
  }
}
