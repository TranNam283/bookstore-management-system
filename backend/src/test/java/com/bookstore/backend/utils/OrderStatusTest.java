package com.bookstore.backend.utils;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.bookstore.backend.utils.OrderStatus.Actor;
import org.junit.jupiter.api.Test;

/** Máy trạng thái hóa đơn: ai được chuyển trạng thái nào. */
class OrderStatusTest {

  @Test
  void customer_canOnlyCancelBeforeConfirmation() {
    assertTrue(OrderStatus.canChange(Actor.CUSTOMER, -1, 4));
    assertTrue(OrderStatus.canChange(Actor.CUSTOMER, 0, 4));
    assertFalse(OrderStatus.canChange(Actor.CUSTOMER, 1, 4));
    assertFalse(OrderStatus.canChange(Actor.CUSTOMER, 2, 4));
    assertFalse(OrderStatus.canChange(Actor.CUSTOMER, 0, 1));
  }

  @Test
  void staff_confirmsAndCancels_butNeverShips() {
    assertTrue(OrderStatus.canChange(Actor.STAFF, 0, 1));
    assertTrue(OrderStatus.canChange(Actor.STAFF, 0, 4));
    assertTrue(OrderStatus.canChange(Actor.STAFF, 1, 4));
    assertTrue(OrderStatus.canChange(Actor.STAFF, 3, 5)); // duyệt trả hàng
    assertFalse(OrderStatus.canChange(Actor.STAFF, 1, 2));
    assertFalse(OrderStatus.canChange(Actor.STAFF, 2, 3));
    assertFalse(OrderStatus.canChange(Actor.STAFF, 2, 6));
    assertFalse(OrderStatus.canChange(Actor.STAFF, 2, 4));
    assertFalse(OrderStatus.canChange(Actor.STAFF, -1, 1)); // chưa thanh toán
  }

  @Test
  void carrier_movesOnlyAlongDelivery() {
    assertTrue(OrderStatus.canChange(Actor.CARRIER, 1, 2));
    assertTrue(OrderStatus.canChange(Actor.CARRIER, 2, 3));
    assertTrue(OrderStatus.canChange(Actor.CARRIER, 2, 6));
    assertFalse(OrderStatus.canChange(Actor.CARRIER, 0, 2)); // chưa xác nhận
    assertFalse(OrderStatus.canChange(Actor.CARRIER, 1, 3)); // chưa lấy hàng
    assertFalse(OrderStatus.canChange(Actor.CARRIER, 4, 2)); // đơn đã hủy
  }

  @Test
  void paymentGateway_andSystem_onlyTouchAwaitingPayment() {
    assertTrue(OrderStatus.canChange(Actor.PAYMENT, -1, 0));
    assertTrue(OrderStatus.canChange(Actor.PAYMENT, -1, 4));
    assertFalse(OrderStatus.canChange(Actor.PAYMENT, 0, 1));
    assertTrue(OrderStatus.canChange(Actor.SYSTEM, -1, 4));
    assertFalse(OrderStatus.canChange(Actor.SYSTEM, 0, 4));
  }

  @Test
  void finishedStatuses_cannotChange() {
    for (Actor actor : Actor.values()) {
      for (int from : new int[] {4, 5, 6}) {
        for (int to = -1; to <= 6; to++) {
          assertFalse(OrderStatus.canChange(actor, from, to), actor + " " + from + "->" + to);
        }
      }
    }
  }

  @Test
  void stockIsHeldOnlyWhileOrderIsActive() {
    assertFalse(OrderStatus.holdsStock(-1)); // MoMo chưa thanh toán: chưa trừ kho
    assertTrue(OrderStatus.holdsStock(0));
    assertTrue(OrderStatus.holdsStock(3));
    assertFalse(OrderStatus.holdsStock(4));
    assertFalse(OrderStatus.holdsStock(6));
  }

  @Test
  void rejection_explainsWhoDoesTheStep() {
    assertTrue(
        OrderStatus.explainRejection(Actor.STAFF, 1, 2).contains("đơn vị vận chuyển cập nhật"));
    assertTrue(OrderStatus.explainRejection(Actor.STAFF, -1, 1).contains("chưa thanh toán"));
    assertTrue(OrderStatus.explainRejection(Actor.CUSTOMER, 1, 4).contains("liên hệ cửa hàng"));
    assertTrue(OrderStatus.explainRejection(Actor.STAFF, 4, 1).contains("Đã hủy"));
  }
}
