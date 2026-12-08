package com.lautarorisso.eCommerce_api.model;

import java.math.BigDecimal;
import java.security.SecureRandom;
import java.time.Duration;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;

import com.lautarorisso.eCommerce_api.enums.CancelReason;
import com.lautarorisso.eCommerce_api.enums.OrderStatus;
import com.lautarorisso.eCommerce_api.enums.PaymentMethod;
import com.lautarorisso.eCommerce_api.enums.ReturnReason;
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

  private LocalDateTime deliveredAt;
  @Enumerated(EnumType.STRING)
  @Column(length = 30)
  private ReturnReason returnReason;
  @Column(length = 500)
  private String returnComment;
  private LocalDateTime returnRequestedAt;
  @Column(length = 40)
  private String returnTrackingNumber;
  @Column(length = 300)
  private String returnRejectionReason;
  private LocalDateTime returnedAt;

  /** How long after delivery a customer can ask for a return. */
  public static final Duration RETURN_WINDOW = Duration.ofDays(30);
  private static final SecureRandom RANDOM = new SecureRandom();
  private static final String CODE_CHARS = "ABCDEFGHJKLMNPQRSTUVWXYZ23456789";

  public OrderEntity(UserEntity user, String shippingAddress) {
    this(user);
    if (shippingAddress == null || shippingAddress.isBlank()) {
      throw new IllegalArgumentException("Shipping address cannot be empty");
    }
    this.shippingAddress = shippingAddress.trim();
  }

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

  /** Ships to the address the customer gave, with a tracking number made here. Returns that number. */
  public String markAsShipped() {
    return markAsShipped(null);
  }

  /**
   * Same, for orders placed before customers gave their address: those need {@code addressIfMissing}, which is
   * ignored when the order already has one (the customer's address wins).
   */
  public String markAsShipped(String addressIfMissing) {
    if (status != OrderStatus.PAID) {
      throw new IllegalStateException("Only paid orders can be shipped");
    }
    if (shippingAddress == null || shippingAddress.isBlank()) {
      if (addressIfMissing == null || addressIfMissing.isBlank()) {
        throw new IllegalArgumentException("Shipping address cannot be empty: this order has none, send one to ship it");
      }
      this.shippingAddress = addressIfMissing.trim();
    }
    this.trackingNumber = code("MOS");
    this.shippedAt = LocalDateTime.now();
    this.status = OrderStatus.SHIPPED;
    return trackingNumber;
  }

  public void markAsDelivered() {
    if (status != OrderStatus.SHIPPED) {
      throw new IllegalStateException("Only shipped orders can be delivered");
    }
    if (this.shippedAt == null) {
      throw new IllegalStateException("Order has no shipped date");
    }
    this.status = OrderStatus.DELIVERED;
    this.deliveredAt = LocalDateTime.now();
  }

  // Returns: DELIVERED -> RETURN_REQUESTED -> RETURN_APPROVED -> RETURNED, or back to DELIVERED if rejected.

  /** The customer asks to send the order back. One request per order, within the return window. */
  public void requestReturn(ReturnReason reason, String comment, LocalDateTime now) {
    if (status != OrderStatus.DELIVERED) {
      throw new IllegalStateException("Only delivered orders can be returned");
    }
    if (returnRequestedAt != null) {
      throw new IllegalStateException("A return was already requested for this order");
    }
    // Policy for orders delivered before deliveredAt existed: count the window from shipment. Delivery always comes
    // after shipment, so this can only shorten the customer's 30 days, never extend them.
    LocalDateTime delivered = deliveredAt != null ? deliveredAt : shippedAt;
    if (delivered != null && now.isAfter(delivered.plus(RETURN_WINDOW))) {
      throw new IllegalStateException("The return window of 30 days after delivery is over");
    }
    if (reason == null) {
      throw new IllegalArgumentException("Return reason cannot be null");
    }
    this.returnReason = reason;
    this.returnComment = comment == null || comment.isBlank() ? null : comment.trim();
    this.returnRequestedAt = now;
    this.status = OrderStatus.RETURN_REQUESTED;
  }

  /** The store accepts the return and gives the customer a code to ship the package back. Returns that code. */
  public String approveReturn() {
    if (status != OrderStatus.RETURN_REQUESTED) {
      throw new IllegalStateException("Only requested returns can be approved");
    }
    this.returnTrackingNumber = code("DEV");
    this.status = OrderStatus.RETURN_APPROVED;
    return returnTrackingNumber;
  }

  /** The store turns the return down: the order stays delivered and cannot be returned again. */
  public void rejectReturn(String reason) {
    if (status != OrderStatus.RETURN_REQUESTED) {
      throw new IllegalStateException("Only requested returns can be rejected");
    }
    if (reason == null || reason.isBlank()) {
      throw new IllegalArgumentException("Rejection reason cannot be empty");
    }
    this.returnRejectionReason = reason.trim();
    this.status = OrderStatus.DELIVERED;
  }

  /** The package is back at the store: its units return to available stock. The caller refunds the payment. */
  public void completeReturn(LocalDateTime now) {
    if (status != OrderStatus.RETURN_APPROVED) {
      throw new IllegalStateException("Only approved returns can be received");
    }
    if (stockStatus == StockStatus.COMMITTED) {
      for (OrderItemEntity item : items) {
        item.getProduct().returnSold(item.getQuantity());
      }
      this.stockStatus = StockStatus.RELEASED;
    }
    this.returnedAt = now;
    this.status = OrderStatus.RETURNED;
  }

  private static String code(String prefix) {
    StringBuilder code = new StringBuilder(prefix).append('-');
    for (int i = 0; i < 10; i++) {
      code.append(CODE_CHARS.charAt(RANDOM.nextInt(CODE_CHARS.length())));
    }
    return code.toString();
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
