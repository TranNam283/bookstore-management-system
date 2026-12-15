package com.bookstore.backend.service;

import com.bookstore.backend.cache.CacheNames;
import com.bookstore.backend.cache.DataCacheRegistry;
import com.bookstore.backend.cache.ListCache;
import com.bookstore.backend.dto.OrderDTO;
import com.bookstore.backend.dto.OrderDetailDTO;
import com.bookstore.backend.dto.OrderStatusHistoryDTO;
import com.bookstore.backend.dto.search.AdvancedSearchRequest;
import com.bookstore.backend.dto.search.SearchCondition;
import com.bookstore.backend.dto.search.SearchGroup;
import com.bookstore.backend.dto.search.SearchResponse;
import com.bookstore.backend.entities.Book;
import com.bookstore.backend.entities.Cart;
import com.bookstore.backend.entities.Order;
import com.bookstore.backend.entities.OrderDetail;
import com.bookstore.backend.entities.Payment;
import com.bookstore.backend.entities.Shipment;
import com.bookstore.backend.entities.User;
import com.bookstore.backend.repository.BookRepository;
import com.bookstore.backend.repository.CartRepository;
import com.bookstore.backend.repository.OrderRepository;
import com.bookstore.backend.repository.PaymentRepository;
import com.bookstore.backend.repository.UserRepository;
import com.bookstore.backend.service.PromotionService.AppliedDiscount;
import com.bookstore.backend.service.VoucherService.VoucherQuote;
import com.bookstore.backend.utils.AdvancedFilter;
import com.bookstore.backend.utils.OrderStatus;
import com.bookstore.backend.utils.OrderStatus.Actor;
import com.bookstore.backend.utils.ShipmentMapper;
import com.bookstore.backend.utils.ValidationUtils;
import jakarta.persistence.EntityNotFoundException;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Random;
import java.util.TreeSet;
import java.util.stream.Collectors;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class OrderService {

  private final OrderRepository orderRepository;
  private final UserRepository userRepository;
  private final BookRepository bookRepository;
  private final CartRepository cartRepository;
  private final PaymentRepository paymentRepository;
  private final MomoService momoService;
  private final DataCacheRegistry cacheRegistry;
  private final StockService stockService;
  private final ExportReceiptService exportReceiptService;
  private final PromotionService promotionService;
  private final VoucherService voucherService;

  public static final Map<Integer, String> STATUS_NOTE =
      Map.of(
          0, "Chờ xác nhận",
          1, "Xác nhận đơn hàng",
          2, "Đơn vị vận chuyển đã lấy hàng",
          3, "Giao hàng thành công",
          4, "Hủy đơn hàng",
          5, "Duyệt trả hàng",
          6, "Giao hàng thất bại");

  // Yêu cầu trả hàng của khách
  public static final String RETURN_REQUESTED = "REQUESTED";
  public static final String RETURN_APPROVED = "APPROVED";
  public static final String RETURN_REJECTED = "REJECTED";

  // Đơn MoMo chưa thanh toán quá thời hạn này thì hệ thống tự hủy
  @Value("${app.payment.timeout-minutes:15}")
  private int paymentTimeoutMinutes = 15;

  // Khách được yêu cầu trả hàng trong số ngày này kể từ khi nhận hàng
  @Value("${app.order.return-days:7}")
  private int returnDays = 7;

  // Danh sách đơn hàng trên RAM (phiên 10 phút) dùng cho tìm kiếm & thống kê
  private final ListCache<OrderDTO> orderCache;
  private final AdvancedFilter<OrderDTO> orderFilter = buildOrderFilter();

  public OrderService(
      OrderRepository orderRepository,
      UserRepository userRepository,
      BookRepository bookRepository,
      CartRepository cartRepository,
      PaymentRepository paymentRepository,
      MomoService momoService,
      DataCacheRegistry cacheRegistry,
      StockService stockService,
      ExportReceiptService exportReceiptService,
      PromotionService promotionService,
      VoucherService voucherService) {
    this.orderRepository = orderRepository;
    this.userRepository = userRepository;
    this.bookRepository = bookRepository;
    this.cartRepository = cartRepository;
    this.paymentRepository = paymentRepository;
    this.momoService = momoService;
    this.cacheRegistry = cacheRegistry;
    this.stockService = stockService;
    this.exportReceiptService = exportReceiptService;
    this.promotionService = promotionService;
    this.voucherService = voucherService;
    this.orderCache = cacheRegistry.register(CacheNames.ORDERS, this::loadOrdersFromDatabase);
  }

  // tạo order code
  private String generateOrderCode() {
    String chars = "ABCDEFGHIJKLMNOPQRSTUVWXYZ0123456789";
    Random random = new Random();
    StringBuilder sb = new StringBuilder();
    for (int i = 0; i < 6; i++) {
      sb.append(chars.charAt(random.nextInt(chars.length())));
    }
    return sb.toString();
  }

  private OrderDetailDTO convertToDetailDTO(OrderDetail detail) {
    OrderDetailDTO dto = new OrderDetailDTO();
    dto.setBookId(detail.getBook().getId());
    dto.setTitle(detail.getBook().getTitle());

    if (detail.getBook().getImages() != null && !detail.getBook().getImages().isEmpty()) {
      List<String> images =
          detail.getBook().getImages().stream()
              .sorted(Comparator.comparing(img -> img.getCreatedAt()))
              .map(img -> img.getImage())
              .collect(Collectors.toList());
      dto.setImages(images);
    } else {
      dto.setImages(Collections.emptyList());
    }

    dto.setQuantity(detail.getQuantity());
    dto.setPrice(detail.getPrice());
    dto.setDiscount(detail.getDiscount());

    int qty = detail.getQuantity() == null ? 0 : detail.getQuantity();
    double price = detail.getPrice() == null ? 0 : detail.getPrice();
    double discount = detail.getDiscount() == null ? 0 : detail.getDiscount();
    dto.setSubtotal(detail.getSubtotal() != null ? detail.getSubtotal() : qty * price);
    dto.setDiscountAmount(
        detail.getDiscountAmount() != null ? detail.getDiscountAmount() : qty * discount);
    dto.setLineTotal(
        detail.getLineTotal() != null ? detail.getLineTotal() : qty * (price - discount));
    if (detail.getPromotion() != null) {
      dto.setPromotionId(detail.getPromotion().getId());
      dto.setPromotionName(detail.getPromotion().getName());
    }

    return dto;
  }

  private OrderDTO convertToDTO(Order order) {
    OrderDTO dto = new OrderDTO();
    dto.setId(order.getId());
    dto.setOrderCode(order.getOrderCode());
    dto.setFullname(order.getFullname());
    dto.setPhone(order.getPhone());
    dto.setSpeaddress(order.getSpeaddress());
    dto.setCity(order.getCity());
    dto.setWard(order.getWard());
    dto.setPaymethod(order.getPaymethod());
    dto.setStatus(order.getStatus());
    dto.setTotal(order.getTotal());
    dto.setSubtotal(order.getSubtotal());
    dto.setDiscountTotal(order.getDiscountTotal());
    dto.setOrderDiscount(order.getOrderDiscount() == null ? 0 : order.getOrderDiscount());
    if (order.getOrderPromotion() != null) {
      dto.setOrderPromotionId(order.getOrderPromotion().getId());
      dto.setOrderPromotionName(order.getOrderPromotion().getName());
    }
    dto.setVoucherCode(order.getVoucherCode());
    dto.setVoucherDiscount(order.getVoucherDiscount() == null ? 0 : order.getVoucherDiscount());
    dto.setCreatedAt(order.getCreatedAt());
    dto.setConfirmedAt(order.getConfirmedAt());
    dto.setHistory(
        order.getHistory() == null
            ? List.of()
            : order.getHistory().stream()
                .map(
                    h ->
                        OrderStatusHistoryDTO.builder()
                            .fromStatus(h.getFromStatus())
                            .toStatus(h.getToStatus())
                            .staffName(h.getStaff() != null ? h.getStaff().getFullname() : null)
                            .actor(h.getActor())
                            .note(h.getNote())
                            .createdAt(h.getCreatedAt())
                            .build())
                .collect(Collectors.toList()));
    dto.setExportReceiptCode(
        order.getExportReceipt() != null ? order.getExportReceipt().getReceiptCode() : null);
    dto.setAccountEmail(order.getUser() != null ? order.getUser().getEmail() : null);
    dto.setShipment(ShipmentMapper.toDTO(order.getShipment(), false));
    dto.setCancelReason(order.getCancelReason());
    dto.setCancelledBy(order.getCancelledBy());
    dto.setDeliveredAt(order.getDeliveredAt());
    dto.setReturnStatus(order.getReturnStatus());
    dto.setReturnReason(order.getReturnReason());
    dto.setReturnRequestedAt(order.getReturnRequestedAt());
    if (Objects.equals(order.getStatus(), OrderStatus.AWAITING_PAYMENT)
        && order.getCreatedAt() != null) {
      dto.setPaymentExpiresAt(order.getCreatedAt().plusMinutes(paymentTimeoutMinutes));
    }

    if (order.getStaff() != null) {
      dto.setStaffId(order.getStaff().getId());
      dto.setStaffName(order.getStaff().getFullname());
    }

    if (order.getItems() != null && !order.getItems().isEmpty()) {
      List<OrderDetailDTO> detailDTOs =
          order.getItems().stream().map(this::convertToDetailDTO).collect(Collectors.toList());
      dto.setItems(detailDTOs);
    } else {
      dto.setItems(Collections.emptyList());
    }
    dto.setTotalQuantity(
        dto.getItems().stream()
            .mapToInt(item -> item.getQuantity() == null ? 0 : item.getQuantity())
            .sum());

    return dto;
  }

  // ===================================================== cache & tìm kiếm (admin)

  private List<OrderDTO> loadOrdersFromDatabase() {
    return orderRepository.findAll(Sort.by("createdAt").descending()).stream()
        .map(this::convertToDTO)
        .collect(Collectors.toList());
  }

  /** Danh sách đơn hàng trên RAM, chỉ đọc lại database khi hết phiên hoặc có thay đổi. */
  public List<OrderDTO> getCachedOrders() {
    return orderCache.get();
  }

  public Instant getOrdersCachedAt() {
    return orderCache.getLoadedAt();
  }

  private void invalidateCaches() {
    // đơn hàng thay đổi -> tồn kho / số lượng bán của sách cũng thay đổi
    cacheRegistry.invalidate(CacheNames.ORDERS, CacheNames.BOOKS);
  }


  private static AdvancedFilter<OrderDTO> buildOrderFilter() {
    return new AdvancedFilter<OrderDTO>()
        .text("orderCode", OrderDTO::getOrderCode)
        .text("fullname", OrderDTO::getFullname)
        .text("accountEmail", OrderDTO::getAccountEmail)
        .text("phone", OrderDTO::getPhone)
        .text("city", OrderDTO::getCity)
        .text("paymethod", OrderDTO::getPaymethod)
        .text("staffId", OrderDTO::getStaffId)
        .text("staffName", OrderDTO::getStaffName)
        .text("voucherCode", OrderDTO::getVoucherCode)
        .text(
            "bookTitle",
            order ->
                order.getItems() == null
                    ? List.of()
                    : order.getItems().stream().map(OrderDetailDTO::getTitle).toList())
        .number("status", OrderDTO::getStatus)
        .number("total", OrderDTO::getTotal)
        .number("subtotal", OrderDTO::getSubtotal)
        .number("discountTotal", OrderDTO::getDiscountTotal)
        .number("orderDiscount", OrderDTO::getOrderDiscount)
        .number("voucherDiscount", OrderDTO::getVoucherDiscount)
        .number("totalQuantity", OrderDTO::getTotalQuantity)
        .date("createdAt", OrderDTO::getCreatedAt)
        .date("confirmedAt", OrderDTO::getConfirmedAt)
        .keyword(
            OrderDTO::getOrderCode,
            OrderDTO::getFullname,
            OrderDTO::getAccountEmail,
            OrderDTO::getPhone);
  }

  /** Tìm kiếm nâng cao trên danh sách RAM: (điều kiện AND/OR) + sắp xếp + phân trang. */
  public SearchResponse<OrderDTO> searchOrders(AdvancedSearchRequest request) {
    return orderFilter.search(
        getCachedOrders(), request, "createdAt", OrderService::summarize, getOrdersCachedAt());
  }

  /** Toàn bộ hóa đơn khớp bộ lọc nâng cao (không phân trang) - dùng khi xuất Excel. */
  public List<OrderDTO> filterOrders(AdvancedSearchRequest request) {
    return orderFilter.filterAll(getCachedOrders(), request, "createdAt");
  }

  private static Map<String, Object> summarize(List<OrderDTO> orders) {
    Map<String, Object> summary = new LinkedHashMap<>();
    summary.put("count", orders.size());
    summary.put("subtotal", orders.stream().mapToDouble(o -> nz(o.getSubtotal())).sum());
    summary.put("discountTotal", orders.stream().mapToDouble(o -> nz(o.getDiscountTotal())).sum());
    summary.put("orderDiscount", orders.stream().mapToDouble(o -> nz(o.getOrderDiscount())).sum());
    summary.put(
        "voucherDiscount", orders.stream().mapToDouble(o -> nz(o.getVoucherDiscount())).sum());
    summary.put("total", orders.stream().mapToDouble(o -> nz(o.getTotal())).sum());
    summary.put(
        "totalQuantity",
        orders.stream()
            .mapToInt(o -> o.getTotalQuantity() == null ? 0 : o.getTotalQuantity())
            .sum());
    return summary;
  }

  private static double nz(Double value) {
    return value == null ? 0 : value;
  }

  /** Giá trị gợi ý cho bộ lọc (thành phố, phương thức thanh toán, nhân viên). */
  public Map<String, Object> getSearchOptions() {
    List<OrderDTO> orders = getCachedOrders();
    Map<String, String> staffs = new LinkedHashMap<>();
    orders.stream()
        .filter(o -> o.getStaffId() != null)
        .forEach(o -> staffs.putIfAbsent(o.getStaffId(), o.getStaffName()));

    Map<String, Object> options = new LinkedHashMap<>();
    options.put(
        "cities",
        orders.stream()
            .map(OrderDTO::getCity)
            .filter(Objects::nonNull)
            .collect(Collectors.toCollection(TreeSet::new)));
    options.put(
        "paymethods",
        orders.stream()
            .map(OrderDTO::getPaymethod)
            .filter(Objects::nonNull)
            .collect(Collectors.toCollection(TreeSet::new)));
    options.put(
        "staffs",
        staffs.entrySet().stream()
            .map(e -> Map.of("id", e.getKey(), "name", String.valueOf(e.getValue())))
            .toList());
    return options;
  }

  // order cho admin

  // lấy tất cả orders (lọc đơn giản theo mã đơn, trạng thái, khoảng ngày) - dùng cache RAM
  public Page<OrderDTO> getAllOrders(
      int page, int limit, String orderCode, Integer status, LocalDate start, LocalDate end) {
    List<SearchCondition> conditions = new ArrayList<>();
    if (status != null) {
      conditions.add(new SearchCondition("status", "=", String.valueOf(status)));
    }
    if (start != null) {
      conditions.add(new SearchCondition("createdAt", ">=", start.toString()));
    }
    if (end != null) {
      conditions.add(new SearchCondition("createdAt", "<=", end.toString()));
    }
    AdvancedSearchRequest request = new AdvancedSearchRequest();
    request.setKeyword(orderCode);
    request.setGroups(List.of(new SearchGroup("AND", conditions)));
    request.setPage(page);
    request.setLimit(limit);

    SearchResponse<OrderDTO> result = searchOrders(request);
    Pageable pageable = PageRequest.of(Math.max(page - 1, 0), Math.max(limit, 1));
    return new PageImpl<>(result.getItems(), pageable, result.getTotal());
  }

  // đếm số lượng order có status đó (tính trên danh sách RAM)
  public Map<Integer, Long> getOrderCountByStatus(List<Integer> statuses) {
    Map<Integer, Long> counts =
        getCachedOrders().stream()
            .filter(o -> o.getStatus() != null && statuses.contains(o.getStatus()))
            .collect(Collectors.groupingBy(OrderDTO::getStatus, Collectors.counting()));
    Map<Integer, Long> map = new HashMap<>(counts);
    for (Integer s : statuses) {
      map.putIfAbsent(s, 0L);
    }
    return map;
  }

  // lấy 1 order theo id
  public OrderDTO getOrderById(String id) {
    Order order =
        orderRepository
            .findById(id)
            .orElseThrow(() -> new EntityNotFoundException("Đơn hàng không tìm thấy"));
    return convertToDTO(order);
  }

  // ===================================================== chuyển trạng thái (máy trạng thái)

  // trạng thái giao dịch trong bảng payment
  public static final int PAYMENT_SUCCESS = 1;
  public static final int PAYMENT_REFUND = 0;

  private Order findOrder(String orderId) {
    return orderRepository
        .findById(orderId)
        .orElseThrow(() -> new EntityNotFoundException("Đơn hàng không tìm thấy"));
  }

  /** Nhân viên (quản trị / bán hàng / kho) theo id, null nếu không phải nhân viên. */
  private User findStaff(String staffId) {
    if (staffId == null || staffId.isBlank()) {
      return null;
    }
    return userRepository
        .findById(staffId)
        .filter(u -> u.getRole() != null && u.getRole() >= 0 && u.getRole() <= 2)
        .orElse(null);
  }

  /**
   * Mọi lần đổi trạng thái hóa đơn đều đi qua hàm này: kiểm tra theo máy trạng thái {@link
   * OrderStatus} xem người thực hiện có được chuyển không, rồi làm các việc đi kèm (hoàn kho, hoàn
   * voucher, hoàn tiền, ghi nhận tiền thu hộ, lập phiếu xuất kho) và ghi lịch sử.
   */
  private Order changeStatus(Order order, int to, Actor actor, User staff, String note) {
    int from = order.getStatus() == null ? OrderStatus.PENDING : order.getStatus();
    if (!OrderStatus.canChange(actor, from, to)) {
      throw new IllegalStateException(OrderStatus.explainRejection(actor, from, to));
    }
    boolean closedWithoutSale =
        to == OrderStatus.CANCELLED
            || to == OrderStatus.RETURNED
            || to == OrderStatus.DELIVERY_FAILED;

    // đơn kết thúc mà không bán được: trả hàng về kho (chỉ khi đơn đã trừ kho)
    if (closedWithoutSale && OrderStatus.holdsStock(from)) {
      restock(order, staff, to);
    }
    // hủy đơn -> hoàn lượt dùng voucher cho khách (trả hàng / giao thất bại thì không hoàn)
    if (to == OrderStatus.CANCELLED) {
      voucherService.release(order.getId());
    }
    // khách đã trả tiền mà đơn không thành -> hoàn tiền
    if (closedWithoutSale) {
      refundIfPaid(order, note);
    }
    // nhân viên xác nhận đơn
    if (to == OrderStatus.CONFIRMED && order.getStaff() == null && staff != null) {
      order.setStaff(staff);
      order.setConfirmedAt(LocalDateTime.now());
    }
    if (to == OrderStatus.DELIVERED) {
      order.setDeliveredAt(LocalDateTime.now());
      recordCodCollected(order);
    }

    order.setStatus(to);
    order.addHistory(from, to, actor == Actor.STAFF ? staff : null, note, actor.name());
    Order saved = orderRepository.save(order);

    // đơn vị vận chuyển lấy hàng -> hàng rời kho -> lập phiếu xuất kho bán hàng
    if (to == OrderStatus.SHIPPING) {
      User handover = order.getShipment() != null ? order.getShipment().getCreatedBy() : staff;
      exportReceiptService.createForOrder(saved, handover);
    }
    invalidateCaches();
    return saved;
  }

  /** Trả hàng về kho + ghi thẻ kho. */
  private void restock(Order order, User staff, int to) {
    if (order.getItems() == null) {
      return;
    }
    String note =
        to == OrderStatus.CANCELLED
            ? "Hủy đơn - hoàn kho"
            : to == OrderStatus.RETURNED
                ? "Trả hàng - hoàn kho"
                : "Giao thất bại - hàng hoàn về kho";
    for (OrderDetail detail : order.getItems()) {
      Book book = detail.getBook();
      book.setStock(book.getStock() + detail.getQuantity());
      bookRepository.save(book);
      stockService.record(
          book,
          detail.getQuantity(),
          StockService.CANCEL_RETURN,
          "ORDER",
          order.getId(),
          order.getOrderCode(),
          staff,
          note);
    }
  }

  /**
   * Khách đã trả tiền (MoMo trả trước, hoặc COD đã thu khi giao hàng) mà đơn bị hủy / trả hàng /
   * giao thất bại thì hoàn tiền: MoMo hoàn qua cổng thanh toán, COD hoàn tiền mặt / chuyển khoản.
   * Mỗi đơn chỉ hoàn một lần.
   */
  private void refundIfPaid(Order order, String reason) {
    Payment paid =
        paymentRepository
            .findFirstByOrder_IdAndStatusOrderByCreatedAtDesc(order.getId(), PAYMENT_SUCCESS)
            .orElse(null);
    if (paid == null
        || paymentRepository.existsByOrder_IdAndStatus(order.getId(), PAYMENT_REFUND)) {
      return;
    }
    double amount = paid.getAmount() != null ? paid.getAmount() : nz(order.getTotal());
    if ("momo".equalsIgnoreCase(paid.getPaymethod())) {
      // lỗi hoàn tiền -> ném lỗi -> rollback, đơn giữ nguyên trạng thái
      momoService.refund(order.getOrderCode(), paid.getTransactionId(), amount, reason);
    }
    paymentRepository.save(
        Payment.builder()
            .order(order)
            .paymethod(paid.getPaymethod())
            .amount(amount)
            .transactionId(paid.getTransactionId())
            .status(PAYMENT_REFUND)
            .build());
  }

  /** Giao thành công đơn COD: đơn vị vận chuyển đã thu hộ tiền của khách -> ghi nhận thanh toán. */
  private void recordCodCollected(Order order) {
    if (!"cod".equalsIgnoreCase(order.getPaymethod())) {
      return;
    }
    Shipment shipment = order.getShipment();
    paymentRepository.save(
        Payment.builder()
            .order(order)
            .paymethod("cod")
            .amount(nz(order.getTotal()))
            .transactionId(shipment != null ? shipment.getTrackingCode() : null)
            .status(PAYMENT_SUCCESS)
            .build());
  }

  /** Hủy đơn: ghi lý do và người hủy; vận đơn chưa lấy hàng thì hủy luôn vận đơn. */
  private Order cancel(Order order, Actor actor, User staff, String reason) {
    String why = reason == null || reason.isBlank() ? null : reason.trim();
    if (why == null) {
      why = actor == Actor.STAFF ? "Cửa hàng hủy đơn" : "Không nêu lý do";
    }
    if (why.length() > 200) {
      why = why.substring(0, 200);
    }
    int from = order.getStatus() == null ? OrderStatus.PENDING : order.getStatus();
    if (!OrderStatus.canChange(actor, from, OrderStatus.CANCELLED)) {
      throw new IllegalStateException(
          OrderStatus.explainRejection(actor, from, OrderStatus.CANCELLED));
    }
    order.setCancelReason(why);
    order.setCancelledBy(actor.name());
    Shipment shipment = order.getShipment();
    if (shipment != null && shipment.canMoveTo(Shipment.CANCELLED)) {
      shipment.setStatus(Shipment.CANCELLED);
      shipment.addEvent(
          Shipment.CANCELLED, "Cửa hàng hủy vận đơn trước khi lấy hàng", null, LocalDateTime.now());
    }
    return changeStatus(
        order, OrderStatus.CANCELLED, actor, staff, actor.label() + " hủy đơn: " + why);
  }

  // ----------------------------------------------------- nhân viên (trang quản trị)

  @Transactional
  public OrderDTO updateOrderStatus(String orderId, Integer status) {
    return updateOrderStatus(orderId, status, null, null);
  }

  @Transactional
  public OrderDTO updateOrderStatus(String orderId, Integer status, String staffId) {
    return updateOrderStatus(orderId, status, staffId, null);
  }

  /**
   * Nhân viên chỉ làm các bước của cửa hàng: xác nhận đơn (0 -> 1) và hủy đơn khi chưa giao cho đơn
   * vị vận chuyển. "Đang giao" / "Giao thành công" / "Giao thất bại" do đơn vị vận chuyển báo về;
   * "Trả hàng" bắt đầu từ yêu cầu của khách.
   */
  @Transactional
  public OrderDTO updateOrderStatus(String orderId, Integer status, String staffId, String reason) {
    Order order = findOrder(orderId);
    if (!OrderStatus.isValid(status)) {
      throw new IllegalArgumentException("Trạng thái không hợp lệ");
    }
    if (status.equals(order.getStatus())) {
      return convertToDTO(order);
    }
    User staff = findStaff(staffId);
    if (status == OrderStatus.CANCELLED) {
      return convertToDTO(cancel(order, Actor.STAFF, staff, reason));
    }
    if (status == OrderStatus.RETURNED
        && Objects.equals(order.getStatus(), OrderStatus.DELIVERED)) {
      throw new IllegalStateException(
          "Trả hàng bắt đầu từ yêu cầu của khách: khi khách gửi yêu cầu, dùng nút \"Duyệt trả"
              + " hàng\"");
    }
    return convertToDTO(changeStatus(order, status, Actor.STAFF, staff, STATUS_NOTE.get(status)));
  }

  /**
   * Nhân viên duyệt yêu cầu trả hàng của khách (đã nhận lại hàng) -> Trả hàng, hoàn kho, hoàn tiền.
   */
  @Transactional
  public OrderDTO approveReturn(String orderId, String staffId) {
    Order order = findOrder(orderId);
    if (!RETURN_REQUESTED.equals(order.getReturnStatus())) {
      throw new IllegalStateException("Đơn không có yêu cầu trả hàng đang chờ duyệt");
    }
    order.setReturnStatus(RETURN_APPROVED);
    return convertToDTO(
        changeStatus(
            order,
            OrderStatus.RETURNED,
            Actor.STAFF,
            findStaff(staffId),
            "Duyệt trả hàng: " + order.getReturnReason()));
  }

  /** Nhân viên từ chối yêu cầu trả hàng (đơn giữ trạng thái Giao thành công). */
  @Transactional
  public OrderDTO rejectReturn(String orderId, String staffId, String reason) {
    Order order = findOrder(orderId);
    if (!RETURN_REQUESTED.equals(order.getReturnStatus())) {
      throw new IllegalStateException("Đơn không có yêu cầu trả hàng đang chờ duyệt");
    }
    String why = reason == null || reason.isBlank() ? "Không đủ điều kiện trả hàng" : reason.trim();
    order.setReturnStatus(RETURN_REJECTED);
    order.addHistory(
        order.getStatus(),
        order.getStatus(),
        findStaff(staffId),
        "Từ chối trả hàng: " + why,
        Actor.STAFF.name());
    Order saved = orderRepository.save(order);
    invalidateCaches();
    return convertToDTO(saved);
  }

  // ----------------------------------------------------- khách hàng

  private Order findCustomerOrder(String userId, String orderCode) {
    return orderRepository
        .findByUserIdAndOrderCode(userId, orderCode)
        .orElseThrow(() -> new EntityNotFoundException("Đơn hàng không tìm thấy"));
  }

  /** Khách tự hủy đơn khi đơn còn "Chờ thanh toán" hoặc "Chờ xác nhận". */
  @Transactional
  public OrderDTO cancelByCustomer(String userId, String orderCode, String reason) {
    if (reason == null || reason.isBlank()) {
      throw new IllegalArgumentException("Vui lòng chọn lý do hủy đơn");
    }
    return convertToDTO(cancel(findCustomerOrder(userId, orderCode), Actor.CUSTOMER, null, reason));
  }

  /** Khách yêu cầu trả hàng trong {@code returnDays} ngày kể từ khi nhận hàng; nhân viên duyệt. */
  @Transactional
  public OrderDTO requestReturn(String userId, String orderCode, String reason) {
    if (reason == null || reason.isBlank()) {
      throw new IllegalArgumentException("Vui lòng nhập lý do trả hàng");
    }
    Order order = findCustomerOrder(userId, orderCode);
    if (!Objects.equals(order.getStatus(), OrderStatus.DELIVERED)) {
      throw new IllegalStateException("Chỉ yêu cầu trả hàng với đơn đã giao thành công");
    }
    if (order.getReturnStatus() != null) {
      throw new IllegalStateException(
          RETURN_REQUESTED.equals(order.getReturnStatus())
              ? "Đơn đã có yêu cầu trả hàng, vui lòng chờ cửa hàng duyệt"
              : "Yêu cầu trả hàng của đơn này đã được xử lý");
    }
    LocalDateTime received =
        order.getDeliveredAt() != null ? order.getDeliveredAt() : order.getCreatedAt();
    if (received != null && received.plusDays(returnDays).isBefore(LocalDateTime.now())) {
      throw new IllegalStateException(
          "Đã quá " + returnDays + " ngày kể từ khi nhận hàng, không thể yêu cầu trả hàng");
    }
    String why = reason.trim().length() > 200 ? reason.trim().substring(0, 200) : reason.trim();
    order.setReturnStatus(RETURN_REQUESTED);
    order.setReturnReason(why);
    order.setReturnRequestedAt(LocalDateTime.now());
    order.addHistory(
        OrderStatus.DELIVERED,
        OrderStatus.DELIVERED,
        null,
        "Khách yêu cầu trả hàng: " + why,
        Actor.CUSTOMER.name());
    Order saved = orderRepository.save(order);
    invalidateCaches();
    return convertToDTO(saved);
  }

  // ----------------------------------------------------- đơn vị vận chuyển (bên thứ 3)

  /** Đơn vị vận chuyển báo về: lấy hàng (-> Đang giao), giao thành công, giao thất bại. */
  @Transactional
  public Order applyCarrierStatus(Order order, int to, String note) {
    return changeStatus(order, to, Actor.CARRIER, null, note);
  }

  public OrderDTO toDTO(Order order) {
    return convertToDTO(order);
  }

  // ----------------------------------------------------- cổng thanh toán MoMo (bên thứ 3)

  /** Kết quả xử lý thanh toán, để chuyển khách về đúng trang. */
  public enum PaymentOutcome {
    PAID,
    FAILED,
    OUT_OF_STOCK,
    LATE_REFUNDED
  }

  public record PaymentResult(PaymentOutcome outcome, String orderCode) {}

  /**
   * Xử lý kết quả thanh toán MoMo (MoMo gọi IPN về server, hoặc chuyển khách về redirectUrl). Chỉ
   * tin kết quả có chữ ký hợp lệ; MoMo báo nhiều lần cho cùng một đơn vẫn chỉ xử lý một lần.
   */
  @Transactional
  public PaymentResult handleMomoResult(Map<String, String> params) {
    if (!momoService.verifySignature(params)) {
      throw new IllegalArgumentException("Chữ ký kết quả thanh toán không hợp lệ");
    }
    String orderCode = MomoService.orderCodeOf(params.get("orderId"));
    Order order =
        orderRepository
            .findByOrderCode(orderCode)
            .orElseThrow(() -> new EntityNotFoundException("Đơn hàng không tìm thấy"));
    int status = order.getStatus() == null ? OrderStatus.PENDING : order.getStatus();

    // thanh toán thất bại / khách hủy giao dịch: đơn vẫn chờ thanh toán đến hết hạn
    if (!MomoService.RESULT_SUCCESS.equals(params.get("resultCode"))) {
      if (status == OrderStatus.AWAITING_PAYMENT) {
        order.addHistory(
            status,
            status,
            null,
            "Thanh toán MoMo không thành công: " + params.getOrDefault("message", ""),
            Actor.PAYMENT.name());
        orderRepository.save(order);
        invalidateCaches();
      }
      return new PaymentResult(PaymentOutcome.FAILED, orderCode);
    }

    if (!String.valueOf(Math.round(nz(order.getTotal()))).equals(params.get("amount"))) {
      throw new IllegalArgumentException("Số tiền thanh toán không khớp với hóa đơn");
    }
    String transId = params.get("transId");

    if (status != OrderStatus.AWAITING_PAYMENT) {
      boolean recorded =
          paymentRepository.existsByOrder_IdAndStatus(order.getId(), PAYMENT_SUCCESS);
      if (status == OrderStatus.CANCELLED) {
        // tiền về sau khi đơn đã hủy (quá hạn / khách hủy) -> ghi nhận rồi hoàn tiền ngay
        if (!recorded) {
          savePayment(order, transId);
          refundIfPaid(order, "Thanh toán sau khi đơn đã hủy");
          order.addHistory(
              status,
              status,
              null,
              "Nhận tiền MoMo sau khi đơn đã hủy - đã hoàn tiền cho khách",
              Actor.PAYMENT.name());
          orderRepository.save(order);
          invalidateCaches();
        }
        return new PaymentResult(PaymentOutcome.LATE_REFUNDED, orderCode);
      }
      // MoMo báo lại (IPN và redirect cùng báo) -> đã xử lý rồi
      return new PaymentResult(PaymentOutcome.PAID, orderCode);
    }

    savePayment(order, transId);

    boolean enoughStock =
        order.getItems() == null
            || order.getItems().stream()
                .allMatch(d -> d.getQuantity() <= nzInt(d.getBook().getStock()));
    if (!enoughStock) {
      // sách đã hết trong lúc khách thanh toán -> hủy đơn, hoàn tiền
      order.setCancelReason("Sách đã hết hàng khi thanh toán - đã hoàn tiền");
      order.setCancelledBy(Actor.PAYMENT.name());
      changeStatus(
          order,
          OrderStatus.CANCELLED,
          Actor.PAYMENT,
          null,
          "Sách đã hết hàng khi thanh toán - hủy đơn, hoàn tiền MoMo");
      return new PaymentResult(PaymentOutcome.OUT_OF_STOCK, orderCode);
    }

    // đủ hàng: trừ kho, chuyển sang Chờ xác nhận, ghi thẻ kho, xóa giỏ hàng
    for (OrderDetail detail : order.getItems()) {
      Book book = detail.getBook();
      book.setStock(book.getStock() - detail.getQuantity());
      bookRepository.save(book);
    }
    Order saved =
        changeStatus(
            order,
            OrderStatus.PENDING,
            Actor.PAYMENT,
            null,
            "Thanh toán MoMo thành công (mã giao dịch " + transId + ")");
    for (OrderDetail detail : saved.getItems()) {
      stockService.record(
          detail.getBook(),
          -detail.getQuantity(),
          StockService.SALE,
          "ORDER",
          saved.getId(),
          saved.getOrderCode(),
          null,
          "Bán hàng (MoMo)");
    }
    if (saved.getUser() != null) {
      cartRepository.findByUserId(saved.getUser().getId()).ifPresent(cartRepository::delete);
    }
    return new PaymentResult(PaymentOutcome.PAID, orderCode);
  }

  private void savePayment(Order order, String transId) {
    paymentRepository.save(
        Payment.builder()
            .order(order)
            .paymethod("momo")
            .amount(nz(order.getTotal()))
            .transactionId(transId)
            .status(PAYMENT_SUCCESS)
            .build());
  }

  private static int nzInt(Integer value) {
    return value == null ? 0 : value;
  }

  /** Hạn thanh toán của đơn chờ thanh toán (null nếu đơn không chờ thanh toán). */
  public boolean isPaymentExpired(OrderDTO order) {
    return order.getPaymentExpiresAt() != null
        && order.getPaymentExpiresAt().isBefore(LocalDateTime.now());
  }

  // order cho customer

  // tạo đơn hàng mặc định status = 0
  @Transactional
  public OrderDTO createOrder(OrderDTO orderDTO, String userId) {
    User user =
        userRepository
            .findById(userId)
            .orElseThrow(() -> new EntityNotFoundException("Người dùng không tìm thấy"));

    if (!ValidationUtils.validatePhone(orderDTO.getPhone())) {
      throw new IllegalArgumentException("Số điện thoại không hợp lệ");
    }

    // cod -> status = 0 (chờ xác nhận)
    // momo -> status = -1 (chờ thanh toán)
    int status = "cod".equalsIgnoreCase(orderDTO.getPaymethod()) ? 0 : -1;

    Order order =
        Order.builder()
            .orderCode(generateOrderCode())
            .fullname(orderDTO.getFullname())
            .phone(orderDTO.getPhone())
            .speaddress(orderDTO.getSpeaddress())
            .city(orderDTO.getCity())
            .ward(orderDTO.getWard())
            .paymethod(orderDTO.getPaymethod())
            .status(status)
            .user(user)
            .createdAt(LocalDateTime.now())
            .build();

    if (orderDTO.getItems() != null && !orderDTO.getItems().isEmpty()) {
      List<OrderDetail> details =
          orderDTO.getItems().stream()
              .map(
                  d -> {
                    Book book =
                        bookRepository
                            .findById(d.getBookId())
                            .orElseThrow(() -> new EntityNotFoundException("Sách không tìm thấy"));

                    if (d.getQuantity() == null || d.getQuantity() <= 0) {
                      throw new IllegalArgumentException("Số lượng không hợp lệ");
                    }

                    // Kiểm tra số lượng
                    if (d.getQuantity() > book.getStock()) {
                      throw new IllegalArgumentException(book.getTitle() + " không đủ số lượng");
                    }

                    // Nếu thanh toán COD trừ số lượng, thanh toán Momo không trừ tồn kho
                    if ("cod".equalsIgnoreCase(orderDTO.getPaymethod())) {
                      book.setStock(book.getStock() - d.getQuantity());
                      bookRepository.save(book);
                    }

                    // Đơn giá lấy từ database (không tin giá client gửi); giảm / cuốn = mức
                    // có lợi nhất giữa giảm giá riêng của sách và chương trình khuyến mãi
                    double price = book.getPrice() != null ? book.getPrice() : 0;
                    AppliedDiscount applied = promotionService.discountFor(book);

                    OrderDetail detail =
                        OrderDetail.builder()
                            .book(book)
                            .order(order)
                            .quantity(d.getQuantity())
                            .price(price)
                            .discount(applied.discount())
                            .promotion(promotionService.getReference(applied.promotionId()))
                            .build();
                    detail.calculateAmounts();
                    return detail;
                  })
              .collect(Collectors.toList());

      // Tính tổng tiền: tiền trước giảm, tổng giảm, thành tiền
      order.setItems(details);
      order.recalculateTotals();

      // Khuyến mãi theo hóa đơn: tự áp chương trình có lợi nhất theo giá trị đơn sau khuyến mãi
      // sản phẩm
      AppliedDiscount orderPromotion = promotionService.orderDiscountFor(order.getTotal());
      if (orderPromotion != null && orderPromotion.promotionId() != null) {
        order.setOrderPromotion(promotionService.getReference(orderPromotion.promotionId()));
        order.setOrderDiscount(orderPromotion.discount());
        order.recalculateTotals();
      }

      // Voucher: kiểm tra lại trên server theo giá trị đơn sau khuyến mãi sản phẩm và hóa đơn
      if (orderDTO.getVoucherCode() != null && !orderDTO.getVoucherCode().isBlank()) {
        VoucherQuote quote =
            voucherService.validate(orderDTO.getVoucherCode(), userId, order.getTotal());
        order.setVoucher(quote.voucher());
        order.setVoucherCode(quote.voucher().getCode());
        order.setVoucherDiscount(quote.discount());
        order.recalculateTotals();
      }

      // xóa giỏ hàng cho phương thức thanh toán COD
      if ("cod".equalsIgnoreCase(orderDTO.getPaymethod())) {
        Cart cart = cartRepository.findByUserId(userId).orElse(null);
        if (cart != null) {
          cartRepository.delete(cart);
        }
      }
    } else {
      order.setTotal(0.0);
    }

    order.addHistory(
        null,
        status,
        null,
        status == 0
            ? "Khách hàng đặt hàng (COD)"
            : "Khách hàng đặt hàng, chờ thanh toán MoMo (hạn " + paymentTimeoutMinutes + " phút)",
        Actor.CUSTOMER.name());
    Order savedOrder = orderRepository.save(order);

    // ghi nhận 1 lượt dùng voucher (hết lượt giữa chừng -> lỗi -> rollback cả hóa đơn)
    if (savedOrder.getVoucher() != null) {
      voucherService.recordUsage(
          savedOrder, savedOrder.getVoucher(), savedOrder.getVoucherDiscount(), user);
    }

    // COD trừ tồn kho ngay khi đặt -> ghi thẻ kho
    if ("cod".equalsIgnoreCase(orderDTO.getPaymethod()) && savedOrder.getItems() != null) {
      for (OrderDetail d : savedOrder.getItems()) {
        stockService.record(
            d.getBook(),
            -d.getQuantity(),
            StockService.SALE,
            "ORDER",
            savedOrder.getId(),
            savedOrder.getOrderCode(),
            null,
            "Bán hàng");
      }
    }
    invalidateCaches();

    return convertToDTO(savedOrder);
  }

  /**
   * Báo giá trước khi đặt hàng (trang thanh toán): đơn giá, giảm giá khuyến mãi từng dòng, giảm
   * voucher, tổng thanh toán. Mã không hợp lệ thì trả lý do trong {@code voucherError}.
   */
  public Map<String, Object> quote(List<OrderDetailDTO> items, String voucherCode, String userId) {
    List<Map<String, Object>> lines = new ArrayList<>();
    double subtotal = 0;
    double discountTotal = 0;
    if (items != null) {
      for (OrderDetailDTO item : items) {
        Book book =
            bookRepository
                .findById(item.getBookId())
                .orElseThrow(() -> new EntityNotFoundException("Sách không tìm thấy"));
        int qty = item.getQuantity() == null ? 0 : item.getQuantity();
        double price = book.getPrice() != null ? book.getPrice() : 0;
        AppliedDiscount applied = promotionService.discountFor(book);
        Map<String, Object> line = new LinkedHashMap<>();
        line.put("bookId", book.getId());
        line.put("title", book.getTitle());
        line.put("quantity", qty);
        line.put("price", price);
        line.put("discount", applied.discount());
        line.put("promotionName", applied.promotionName());
        line.put("lineTotal", qty * (price - applied.discount()));
        lines.add(line);
        subtotal += qty * price;
        discountTotal += qty * applied.discount();
      }
    }
    AppliedDiscount orderPromotion =
        Objects.requireNonNullElse(
            promotionService.orderDiscountFor(subtotal - discountTotal), AppliedDiscount.none(0));
    double orderDiscount = orderPromotion.discount();
    double amount = subtotal - discountTotal - orderDiscount;
    double voucherDiscount = 0;
    Map<String, Object> result = new LinkedHashMap<>();
    if (voucherCode != null && !voucherCode.isBlank()) {
      try {
        VoucherQuote q = voucherService.validate(voucherCode, userId, amount);
        voucherDiscount = q.discount();
        result.put("voucherCode", q.voucher().getCode());
        result.put("voucherName", q.voucher().getName());
      } catch (IllegalArgumentException e) {
        result.put("voucherError", e.getMessage());
      }
    }
    result.put("items", lines);
    result.put("subtotal", subtotal);
    result.put("discountTotal", discountTotal);
    result.put("orderDiscount", orderDiscount);
    result.put("orderPromotionName", orderPromotion.promotionName());
    result.put("voucherDiscount", voucherDiscount);
    result.put("total", Math.max(0, amount - voucherDiscount));
    return result;
  }

  // láy order của customer theo user id và order code
  public OrderDTO getOrderByUserAndCode(String userId, String orderCode) {
    Order order =
        orderRepository
            .findByUserIdAndOrderCode(userId, orderCode)
            .orElseThrow(() -> new EntityNotFoundException("Đơn hàng không tìm thấy"));
    return convertToDTO(order);
  }

  // lấy các orders theo user id và lọc theo status
  public Page<OrderDTO> getOrdersByUserAndStatus(
      String userId, int page, int limit, Integer status) {
    Pageable pageable = PageRequest.of(page - 1, limit, Sort.by("createdAt").descending());
    Page<Order> orderPage;

    // lấy cả đơn chờ thanh toán (-1) để khách thanh toán lại hoặc hủy
    if (status != null) {
      orderPage = orderRepository.findByUserIdAndStatus(userId, status, pageable);
    } else {
      orderPage = orderRepository.findByUserId(userId, pageable);
    }

    return orderPage.map(this::convertToDTO);
  }

  public OrderDTO getOrderByOrderCode(String orderCode) {
    Order order =
        orderRepository
            .findByOrderCode(orderCode)
            .orElseThrow(() -> new EntityNotFoundException("Đơn hàng không tìm thấy"));
    return convertToDTO(order);
  }

  /**
   * Mỗi phút: đơn MoMo chờ thanh toán quá {@code paymentTimeoutMinutes} phút thì hệ thống tự hủy
   * (giữ lại hóa đơn để khách / cửa hàng tra cứu, hoàn lượt voucher). Trước đây đơn bị xóa hẳn.
   */
  @Scheduled(fixedDelay = 60_000, initialDelay = 20_000)
  @Transactional
  public void cancelExpiredPayments() {
    LocalDateTime cutoff = LocalDateTime.now().minusMinutes(paymentTimeoutMinutes);
    for (Order order :
        orderRepository.findByStatusAndCreatedAtBefore(OrderStatus.AWAITING_PAYMENT, cutoff)) {
      cancel(order, Actor.SYSTEM, null, "Quá hạn thanh toán " + paymentTimeoutMinutes + " phút");
    }
  }
}
