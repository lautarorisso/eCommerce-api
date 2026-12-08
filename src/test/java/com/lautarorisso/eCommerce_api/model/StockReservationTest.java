package com.lautarorisso.eCommerce_api.model;

import static org.junit.jupiter.api.Assertions.*;

import java.math.BigDecimal;
import java.time.LocalDateTime;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.test.util.ReflectionTestUtils;

import com.lautarorisso.eCommerce_api.enums.OrderStatus;
import com.lautarorisso.eCommerce_api.enums.PaymentMethod;
import com.lautarorisso.eCommerce_api.enums.Role;
import com.lautarorisso.eCommerce_api.enums.StockStatus;
import com.lautarorisso.eCommerce_api.exceptions.InsufficientResourcesException;

class StockReservationTest {

  @Test
  @DisplayName("restock cannot push a product past the stock limit (no integer overflow)")
  void restock_beyondLimit_isRejected() {
    ProductEntity big = new ProductEntity("Big", "d", java.math.BigDecimal.ONE, ProductEntity.MAX_STOCK - 5);
    org.junit.jupiter.api.Assertions.assertThrows(IllegalArgumentException.class, () -> big.restock(Integer.MAX_VALUE));
    org.junit.jupiter.api.Assertions.assertThrows(IllegalArgumentException.class, () -> big.restock(6));
    big.restock(5);
    org.junit.jupiter.api.Assertions.assertEquals(ProductEntity.MAX_STOCK, big.getStock());
  }

  private final UserEntity user = new UserEntity("john", "john@example.com", "pass", Role.USER);

  private ProductEntity product(int stock) {
    return new ProductEntity("Mouse", "Wireless mouse", BigDecimal.TEN, stock);
  }

  private OrderEntity order(ProductEntity product, int quantity) {
    OrderEntity order = new OrderEntity(user);
    order.addItem(new OrderItemEntity(order, product, quantity, BigDecimal.TEN));
    return order;
  }

  @Test
  @DisplayName("reserve moves available -> reserved and keeps the total")
  void reserve_movesAvailableToReserved() {
    var product = product(10);
    var order = order(product, 3);

    order.reserveStock(PaymentMethod.CARD);

    assertEquals(7, product.getStock());
    assertEquals(3, product.getReservedStock());
    assertEquals(0, product.getSoldStock());
    assertEquals(StockStatus.RESERVED, order.getStockStatus());
    assertTrue(order.getReservationExpiresAt().isBefore(LocalDateTime.now().plusMinutes(16)));
  }

  @Test
  @DisplayName("transfer reservations last longer than card reservations")
  void transfer_hasLongerReservation() {
    var order = order(product(10), 1);
    order.reserveStock(PaymentMethod.TRANSFER);
    assertTrue(order.getReservationExpiresAt().isAfter(LocalDateTime.now().plusHours(23)));
  }

  @Test
  @DisplayName("reserve is all-or-nothing when one item lacks stock")
  void reserve_isAtomic() {
    var enough = product(10);
    var scarce = new ProductEntity("Keyboard", "Mechanical keyboard", BigDecimal.TEN, 1);
    OrderEntity order = new OrderEntity(user);
    order.addItem(new OrderItemEntity(order, enough, 2, BigDecimal.TEN));
    order.addItem(new OrderItemEntity(order, scarce, 5, BigDecimal.TEN));

    assertThrows(InsufficientResourcesException.class, () -> order.reserveStock(PaymentMethod.CARD));

    assertEquals(10, enough.getStock());
    assertEquals(0, enough.getReservedStock());
    assertEquals(StockStatus.NONE, order.getStockStatus());
  }

  @Test
  @DisplayName("paying moves reserved -> sold, and doing it twice changes nothing")
  void pay_commitsOnce() {
    var product = product(10);
    var order = order(product, 3);
    order.reserveStock(PaymentMethod.CARD);

    order.markAsPaid();
    assertFalse(order.commitStock());

    assertEquals(7, product.getStock());
    assertEquals(0, product.getReservedStock());
    assertEquals(3, product.getSoldStock());
    assertEquals(StockStatus.COMMITTED, order.getStockStatus());
  }

  @Test
  @DisplayName("cancelling releases the reservation once; releasing again does not add stock twice")
  void cancel_releasesOnce() {
    var product = product(10);
    var order = order(product, 3);
    order.reserveStock(PaymentMethod.CARD);

    order.cancel(com.lautarorisso.eCommerce_api.enums.CancelReason.CUSTOMER);
    assertFalse(order.releaseStock());

    assertEquals(10, product.getStock());
    assertEquals(0, product.getReservedStock());
    assertEquals(StockStatus.RELEASED, order.getStockStatus());
    assertEquals(OrderStatus.CANCELLED, order.getStatus());
  }

  @Test
  @DisplayName("a paid order cannot be released")
  void release_afterCommit_doesNothing() {
    var product = product(10);
    var order = order(product, 3);
    order.reserveStock(PaymentMethod.CARD);
    order.markAsPaid();

    assertFalse(order.releaseStock());

    assertEquals(7, product.getStock());
    assertEquals(3, product.getSoldStock());
  }

  @Test
  @DisplayName("late payment re-reserves the stock when it is still there")
  void latePayment_reservesAgain() {
    var product = product(10);
    var order = order(product, 3);
    order.reserveStock(PaymentMethod.CARD);
    order.cancel(com.lautarorisso.eCommerce_api.enums.CancelReason.CUSTOMER);

    order.reopenForLatePayment();
    order.markAsPaid();

    assertEquals(OrderStatus.PAID, order.getStatus());
    assertEquals(7, product.getStock());
    assertEquals(3, product.getSoldStock());
  }

  @Test
  @DisplayName("late payment fails cleanly (order stays cancelled) when the stock was sold to someone else")
  void latePayment_withoutStock_staysCancelled() {
    var product = product(3);
    var order = order(product, 3);
    order.reserveStock(PaymentMethod.CARD);
    order.cancel(com.lautarorisso.eCommerce_api.enums.CancelReason.CUSTOMER);
    product.reserve(3); // another customer took it

    assertThrows(InsufficientResourcesException.class, order::reopenForLatePayment);

    assertEquals(OrderStatus.CANCELLED, order.getStatus());
    assertEquals(StockStatus.RELEASED, order.getStockStatus());
    assertEquals(0, product.getStock());
    assertEquals(3, product.getReservedStock());
  }

  @Test
  @DisplayName("isReservationExpired is true only for reserved orders past their deadline")
  void expiration() {
    var order = order(product(10), 1);
    assertFalse(order.isReservationExpired(LocalDateTime.now()));
    order.reserveStock(PaymentMethod.CARD);
    assertFalse(order.isReservationExpired(LocalDateTime.now()));
    ReflectionTestUtils.setField(order, "reservationExpiresAt", LocalDateTime.now().minusSeconds(1));
    assertTrue(order.isReservationExpired(LocalDateTime.now()));
  }
}
