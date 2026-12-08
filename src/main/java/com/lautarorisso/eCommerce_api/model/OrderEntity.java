package com.lautarorisso.eCommerce_api.model;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;

import com.lautarorisso.eCommerce_api.enums.CancelReason;
import com.lautarorisso.eCommerce_api.enums.OrderStatus;
import com.lautarorisso.eCommerce_api.enums.PaymentMethod;
import com.lautarorisso.eCommerce_api.enums.StockStatus;
import com.lautarorisso.eCommerce_api.exceptions.InsufficientResourcesException;

import jakarta.persistence.CascadeType;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.OneToMany;
import jakarta.persistence.Table;
import jakarta.persistence.Version;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;

@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
@Entity
@Table(name = "orders")
public class OrderEntity {
  @Id
  @GeneratedValue(strategy = GenerationType.IDENTITY)
  private Long id;

  @Version
  private Long version;
  @ManyToOne
  @JoinColumn(name = "user_id", nullable = false)
  private UserEntity user;
  @OneToMany(mappedBy = "order", cascade = CascadeType.ALL)
  private List<OrderItemEntity> items;
  @Column(nullable = false, precision = 10, scale = 2)
  private BigDecimal totalPrice;
  @Enumerated(EnumType.STRING)
  @Column(nullable = false)
  private OrderStatus status;
  @Column(nullable = false)
  private LocalDateTime createdAt;
  @Column(length = 500)
  private String shippingAddress;
  private String trackingNumber;
  private LocalDateTime paidAt;
  private LocalDateTime shippedAt;
  @Enumerated(EnumType.STRING)
  @Column(nullable = false, length = 20)
  private StockStatus stockStatus = StockStatus.NONE;
  @Enumerated(EnumType.STRING)
  @Column(length = 20)
  private PaymentMethod paymentMethod;
  private LocalDateTime reservationExpiresAt;
  @Column(length = 64)
  private String paymentId;
  @Column(length = 32)
  private String paymentStatus;

  @Enumerated(EnumType.STRING)
  @Column(length = 20)
  private CancelReason cancelReason;

  public OrderEntity(UserEntity user) {
    if (user == null) {
      throw new IllegalArgumentException("User cannot be null");
    }
    this.user = user;
    this.items = new ArrayList<>();
    this.totalPrice = BigDecimal.ZERO;
    this.status = OrderStatus.PENDING;
    this.createdAt = LocalDateTime.now();
  }

  public void markAsPaid() {
    if (status != OrderStatus.PENDING) {
      throw new IllegalStateException("Only pending orders can be paid");
    }
    commitStock();
    this.paidAt = LocalDateTime.now();
    this.status = OrderStatus.PAID;
  }

  /** available -> reserved for every item. All-or-nothing: nothing changes if any item lacks stock. */
  public void reserveStock(PaymentMethod method) {
    if (stockStatus != StockStatus.NONE) {
      throw new IllegalStateException("Stock was already handled for this order");
    }
    for (OrderItemEntity item : items) {
      if (item.getProduct().getStock() < item.getQuantity()) {
        throw new InsufficientResourcesException(item.getProduct().getName());
      }
    }
    for (OrderItemEntity item : items) {
      item.getProduct().reserve(item.getQuantity());
    }
    this.paymentMethod = method;
    this.reservationExpiresAt = LocalDateTime.now().plus(method.reservationTtl());
    this.stockStatus = StockStatus.RESERVED;
  }

  /** reserved -> available. Returns false (and does nothing) when there is nothing reserved: safe to call twice. */
  public boolean releaseStock() {
    if (stockStatus != StockStatus.RESERVED) {
      return false;
    }
    for (OrderItemEntity item : items) {
      item.getProduct().releaseReservation(item.getQuantity());
    }
    this.stockStatus = StockStatus.RELEASED;
    return true;
  }

  /** reserved -> sold. Returns false (and does nothing) when there is nothing reserved: safe to call twice. */
  public boolean commitStock() {
    if (stockStatus != StockStatus.RESERVED) {
      return false;
    }
    for (OrderItemEntity item : items) {
      item.getProduct().commitReservation(item.getQuantity());
    }
    this.stockStatus = StockStatus.COMMITTED;
    return true;
  }

  public boolean isReservationExpired(LocalDateTime now) {
    return stockStatus == StockStatus.RESERVED && reservationExpiresAt != null && !now.isBefore(reservationExpiresAt);
  }

  public void recordPayment(String paymentId, String paymentStatus) {
    this.paymentId = paymentId;
    this.paymentStatus = paymentStatus;
  }

  /** A payment was approved after the reservation expired: try to take the stock again. */
  public void reopenForLatePayment() {
    if (status != OrderStatus.CANCELLED || stockStatus != StockStatus.RELEASED) {
      throw new IllegalStateException("Only cancelled orders with released stock can be reopened");
    }
    PaymentMethod method = paymentMethod != null ? paymentMethod : PaymentMethod.CARD;
    this.stockStatus = StockStatus.NONE;
    try {
      reserveStock(method);
    } catch (RuntimeException e) {
      this.stockStatus = StockStatus.RELEASED;
      throw e;
    }
    this.status = OrderStatus.PENDING;
    this.cancelReason = null;
  }

  public void markAsShipped(String shippingAddress, String trackingNumber) {
    if (status != OrderStatus.PAID) {
      throw new IllegalStateException("Only paid orders can be shipped");
    }
    if (shippingAddress == null || shippingAddress.isBlank()) {
      throw new IllegalArgumentException("Shipping address cannot be empty");
    }
    if (trackingNumber == null || trackingNumber.isBlank()) {
      throw new IllegalArgumentException("Tracking number cannot be empty");
    }
    this.shippingAddress = shippingAddress;
    this.trackingNumber = trackingNumber;
    this.shippedAt = LocalDateTime.now();
    this.status = OrderStatus.SHIPPED;
  }

  public void markAsDelivered() {
    if (status != OrderStatus.SHIPPED) {
      throw new IllegalStateException("Only shipped orders can be delivered");
    }
    if (this.shippedAt == null) {
      throw new IllegalStateException("Order has no shipped date");
    }
    this.status = OrderStatus.DELIVERED;
  }

  public void cancel(CancelReason reason) {
    if (this.status != OrderStatus.PENDING) {
      throw new IllegalStateException("Only pending orders can be cancelled");
    }
    if (reason == null) {
      throw new IllegalArgumentException("Cancel reason cannot be null");
    }
    this.status = OrderStatus.CANCELLED;
    this.cancelReason = reason;
    releaseStock();
  }

  /**
   * The payment of a paid order was refunded or charged back. If nothing was shipped yet the units go back to
   * available; once shipped they already left the warehouse, so the stock stays as sold.
   */
  public void markAsRefunded() {
    if (status != OrderStatus.PAID && status != OrderStatus.SHIPPED && status != OrderStatus.DELIVERED) {
      throw new IllegalStateException("Only paid, shipped or delivered orders can be refunded");
    }
    if (status == OrderStatus.PAID && stockStatus == StockStatus.COMMITTED) {
      for (OrderItemEntity item : items) {
        item.getProduct().returnSold(item.getQuantity());
      }
      this.stockStatus = StockStatus.RELEASED;
    }
    this.status = OrderStatus.REFUNDED;
  }

  public void addItem(OrderItemEntity orderItem) {
    if (orderItem == null) {
      throw new IllegalArgumentException("Order item cannot be null");
    }
    items.add(orderItem);
    this.totalPrice = this.totalPrice.add(orderItem.getSubtotal());
  }

}
