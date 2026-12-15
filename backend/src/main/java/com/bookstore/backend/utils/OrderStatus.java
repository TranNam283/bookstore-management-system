package com.bookstore.backend.utils;

import java.util.Map;
import java.util.Set;

/**
 * Trạng thái hóa đơn và <b>ai được chuyển trạng thái nào</b> (máy trạng thái), giống quy trình của
 * các sàn bán hàng thực tế:
 *
 * <pre>
 *  -1 Chờ thanh toán  --(cổng thanh toán báo thành công)------------> 0 Chờ xác nhận
 *   0 Chờ xác nhận    --(nhân viên xác nhận)-------------------------> 1 Đã xác nhận (chờ lấy hàng)
 *   1 Đã xác nhận     --(đơn vị vận chuyển lấy hàng)----------------> 2 Đang giao
 *   2 Đang giao       --(đơn vị vận chuyển giao thành công)--------> 3 Giao thành công
 *   2 Đang giao       --(đơn vị vận chuyển giao thất bại, hoàn hàng)-> 6 Giao thất bại
 *   3 Giao thành công --(nhân viên duyệt yêu cầu trả hàng của khách)-> 5 Trả hàng
 *  -1, 0              --(khách hủy)----------------------------------> 4 Đã hủy
 *   0, 1              --(nhân viên hủy, khi chưa giao cho ĐVVC)-----> 4 Đã hủy
 *  -1                 --(hệ thống: quá hạn thanh toán / cổng thanh toán: hết hàng)--> 4 Đã hủy
 * </pre>
 *
 * Nhân viên KHÔNG tự chuyển "Đang giao" / "Giao thành công": hai trạng thái này do đơn vị vận
 * chuyển (bên thứ 3) báo về qua webhook.
 */
public final class OrderStatus {

  public static final int AWAITING_PAYMENT = -1;
  public static final int PENDING = 0;
  public static final int CONFIRMED = 1;
  public static final int SHIPPING = 2;
  public static final int DELIVERED = 3;
  public static final int CANCELLED = 4;
  public static final int RETURNED = 5;
  public static final int DELIVERY_FAILED = 6;

  /** Ai thực hiện việc chuyển trạng thái (lưu ở lịch sử hóa đơn). */
  public enum Actor {
    CUSTOMER("Khách hàng"),
    STAFF("Nhân viên"),
    CARRIER("Đơn vị vận chuyển"),
    PAYMENT("Cổng thanh toán"),
    SYSTEM("Hệ thống");

    private final String label;

    Actor(String label) {
      this.label = label;
    }

    public String label() {
      return label;
    }
  }

  private static final Map<Integer, String> NAMES =
      Map.of(
          AWAITING_PAYMENT, "Chờ thanh toán",
          PENDING, "Chờ xác nhận",
          CONFIRMED, "Đã xác nhận",
          SHIPPING, "Đang giao",
          DELIVERED, "Giao thành công",
          CANCELLED, "Đã hủy",
          RETURNED, "Trả hàng",
          DELIVERY_FAILED, "Giao thất bại");

  /** Bảng chuyển trạng thái: actor -> (trạng thái hiện tại -> các trạng thái được chuyển tới). */
  private static final Map<Actor, Map<Integer, Set<Integer>>> ALLOWED =
      Map.of(
          Actor.CUSTOMER, Map.of(AWAITING_PAYMENT, Set.of(CANCELLED), PENDING, Set.of(CANCELLED)),
          Actor.STAFF,
              Map.of(
                  PENDING, Set.of(CONFIRMED, CANCELLED),
                  CONFIRMED, Set.of(CANCELLED),
                  DELIVERED, Set.of(RETURNED)),
          Actor.CARRIER,
              Map.of(CONFIRMED, Set.of(SHIPPING), SHIPPING, Set.of(DELIVERED, DELIVERY_FAILED)),
          Actor.PAYMENT, Map.of(AWAITING_PAYMENT, Set.of(PENDING, CANCELLED)),
          Actor.SYSTEM, Map.of(AWAITING_PAYMENT, Set.of(CANCELLED)));

  private OrderStatus() {}

  public static String name(Integer status) {
    return status == null ? null : NAMES.get(status);
  }

  public static boolean isValid(Integer status) {
    return status != null && NAMES.containsKey(status);
  }

  public static boolean canChange(Actor actor, int from, int to) {
    return ALLOWED.getOrDefault(actor, Map.of()).getOrDefault(from, Set.of()).contains(to);
  }

  /** Đơn đã kết thúc (không đổi trạng thái được nữa). */
  public static boolean isFinal(int status) {
    return status == CANCELLED || status == RETURNED || status == DELIVERY_FAILED;
  }

  /** Đơn đang giữ hàng trong kho (COD đã đặt hoặc đã thanh toán, chưa kết thúc). */
  public static boolean holdsStock(int status) {
    return status >= PENDING && status <= DELIVERED;
  }

  /** Lý do không được chuyển, để báo cho người dùng biết bước đó do ai làm. */
  public static String explainRejection(Actor actor, int from, int to) {
    if (isFinal(from)) {
      return "Đơn hàng đã ở trạng thái \"" + name(from) + "\", không thể đổi trạng thái";
    }
    if (actor == Actor.STAFF && (to == SHIPPING || to == DELIVERED || to == DELIVERY_FAILED)) {
      return "Trạng thái \""
          + name(to)
          + "\" do đơn vị vận chuyển cập nhật khi lấy hàng / giao hàng, nhân viên không chuyển"
          + " thủ công. Hãy tạo vận đơn để bàn giao đơn cho đơn vị vận chuyển";
    }
    if (actor == Actor.STAFF && from == AWAITING_PAYMENT) {
      return "Đơn chưa thanh toán: chỉ chuyển sang \"Chờ xác nhận\" khi cổng thanh toán báo"
          + " thanh toán thành công";
    }
    if (actor == Actor.STAFF && to == CANCELLED && from >= SHIPPING) {
      return "Đơn đã giao cho đơn vị vận chuyển, không thể hủy";
    }
    if (actor == Actor.CUSTOMER && to == CANCELLED) {
      return from == CONFIRMED
          ? "Đơn đã được cửa hàng xác nhận và đang chuẩn bị giao, bạn không thể tự hủy. Vui lòng"
              + " liên hệ cửa hàng"
          : "Đơn đã giao cho đơn vị vận chuyển, không thể hủy. Bạn có thể yêu cầu trả hàng sau"
              + " khi nhận hàng";
    }
    return "Không thể chuyển đơn từ \"" + name(from) + "\" sang \"" + name(to) + "\"";
  }
}
