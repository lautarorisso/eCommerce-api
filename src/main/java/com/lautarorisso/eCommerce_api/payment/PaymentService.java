package com.lautarorisso.eCommerce_api.payment;

import java.time.Instant;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.util.List;

import org.springframework.security.access.AccessDeniedException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

import com.lautarorisso.eCommerce_api.enums.CancelReason;
import com.lautarorisso.eCommerce_api.enums.OrderStatus;
import com.lautarorisso.eCommerce_api.enums.StockStatus;
import com.lautarorisso.eCommerce_api.exceptions.InsufficientResourcesException;
import com.lautarorisso.eCommerce_api.exceptions.ResourceNotFoundException;
import com.lautarorisso.eCommerce_api.model.OrderEntity;
import com.lautarorisso.eCommerce_api.model.OrderItemEntity;
import com.lautarorisso.eCommerce_api.repository.OrderRepository;
import com.lautarorisso.eCommerce_api.repository.ProductRepository;
import com.lautarorisso.eCommerce_api.security.SecurityUtils;

import io.swagger.v3.oas.annotations.media.Schema;
import lombok.extern.slf4j.Slf4j;

@Slf4j
@Service
public class PaymentService {

  public enum WebhookResult {
    PAID, PAID_AFTER_EXPIRATION, REFUNDED, CANCELLED, RECORDED, DUPLICATE, IGNORED
  }

  @Schema(description = "Wallet checkout for an order")
  public record CheckoutDto(
      @Schema(example = "12") Long orderId,
      @Schema(description = "Payment id in Digital Money House", example = "3f1c2b9e-6a0d-4c1e-9a43-0b7f5e2d8c11") String paymentId,
      @Schema(description = "Digital Money House page where the buyer confirms the payment",
          example = "https://wallet.example/pagar/3f1c2b9e-6a0d-4c1e-9a43-0b7f5e2d8c11") String checkoutUrl,
      @Schema(description = "Until when the stock stays reserved, in UTC", example = "2026-12-07T18:15:00Z") Instant reservationExpiresAt) {
  }

  /** What the locked part of the checkout decided: a request to send to the wallet, or an expired order. */
  private record CheckoutPlan(PaymentGateway.PreferenceRequest request, Instant expiresAt, boolean expired) {
  }

  private final OrderRepository orderRepository;
  private final ProductRepository productRepository;
  private final PaymentGateway gateway;
  private final SecurityUtils securityUtils;
  private final TransactionTemplate tx;

  public PaymentService(OrderRepository orderRepository, ProductRepository productRepository, PaymentGateway gateway,
      SecurityUtils securityUtils, PlatformTransactionManager transactionManager) {
    this.orderRepository = orderRepository;
    this.productRepository = productRepository;
    this.gateway = gateway;
    this.securityUtils = securityUtils;
    this.tx = new TransactionTemplate(transactionManager);
  }

  /**
   * Re-checks the reservation under the order's row lock, commits, and only then asks the wallet for a payment,
   * so a slow provider never holds the lock. An expired reservation is released and stays released.
   */
  public CheckoutDto createCheckout(Long orderId) {
    CheckoutPlan plan = tx.execute(status -> planCheckout(orderId));
    if (plan.expired()) {
      throw new IllegalStateException("The stock reservation expired and was released. Create a new order");
    }
    PaymentGateway.Preference preference = gateway.createPreference(plan.request());
    return new CheckoutDto(orderId, preference.id(), preference.checkoutUrl(), plan.expiresAt());
  }

  private CheckoutPlan planCheckout(Long orderId) {
    OrderEntity order = orderRepository.findByIdForUpdate(orderId)
        .orElseThrow(() -> new ResourceNotFoundException("Order", orderId));
    try {
      securityUtils.assertOwnerOrAdmin(order.getUser().getId());
    } catch (AccessDeniedException e) {
      throw new ResourceNotFoundException("Order", orderId);
    }
    if (order.getStatus() != OrderStatus.PENDING || order.getStockStatus() != StockStatus.RESERVED) {
      throw new IllegalStateException("Only pending orders with reserved stock can be paid");
    }
    // Last check before charging: the reservation must still be alive and cover every item.
    if (order.isReservationExpired(LocalDateTime.now())) {
      order.cancel(CancelReason.EXPIRED);
      saveStock(order);
      orderRepository.save(order);
      return new CheckoutPlan(null, null, true);
    }
    for (OrderItemEntity item : order.getItems()) {
      if (item.getProduct().getReservedStock() < item.getQuantity()) {
        throw new IllegalStateException("Reserved stock no longer covers '" + item.getProduct().getName() + "'");
      }
    }
    List<PaymentGateway.Item> items = order.getItems().stream()
        .map(i -> new PaymentGateway.Item(i.getProduct().getName(), i.getQuantity(), i.getUnitPrice()))
        .toList();
    Instant expiresAt = order.getReservationExpiresAt().atZone(ZoneId.systemDefault()).toInstant();
    return new CheckoutPlan(new PaymentGateway.PreferenceRequest(
        order.getId(), items, order.getPaymentMethod(), order.getReservationExpiresAt()), expiresAt, false);
  }

  /**
   * Applies a payment notification. The payment is read back from the wallet before taking any lock (the webhook
   * body is not trusted); then the order is row-locked, so repeated or concurrent notifications cannot move stock
   * twice. Refunds run inside that transaction on purpose: if one fails everything rolls back, the webhook answers
   * an error and the wallet retries it, and the wallet ignores a second refund of the same payment.
   */
  public WebhookResult processPayment(String paymentId) {
    PaymentGateway.GatewayPayment payment = gateway.getPayment(paymentId);
    Long orderId = parseOrderId(payment.externalReference());
    if (orderId == null) {
      return WebhookResult.IGNORED;
    }
    return tx.execute(status -> apply(orderId, paymentId, payment));
  }

  private WebhookResult apply(Long orderId, String paymentId, PaymentGateway.GatewayPayment payment) {
    OrderEntity order = orderRepository.findByIdForUpdate(orderId).orElse(null);
    if (order == null) {
      log.warn("Payment {} refers to unknown order {}", paymentId, orderId);
      return WebhookResult.IGNORED;
    }
    String status = payment.status() == null ? "" : payment.status();
    switch (status) {
      case "approved":
        return handleApproved(order, payment);
      case "rejected":
      case "cancelled":
        return handleFailed(order, payment);
      case "refunded":
      case "charged_back":
        return handleRefunded(order, paymentId, status);
      default:
        if (order.getStatus() == OrderStatus.PENDING) {
          order.recordPayment(paymentId, status);
          orderRepository.save(order);
          return WebhookResult.RECORDED;
        }
        return WebhookResult.IGNORED;
    }
  }

  private WebhookResult handleApproved(OrderEntity order, PaymentGateway.GatewayPayment payment) {
    if (payment.amount() == null || payment.amount().compareTo(order.getTotalPrice()) != 0) {
      log.error("Payment {} amount {} does not match order {} total {}; ignored",
          payment.id(), payment.amount(), order.getId(), order.getTotalPrice());
      return WebhookResult.IGNORED;
    }
    if (order.getStatus() != OrderStatus.PENDING && order.getStatus() != OrderStatus.CANCELLED) {
      // PAID/SHIPPED/DELIVERED/REFUNDED: the same payment again is a duplicate; a different one is charged twice.
      if (payment.id().equals(order.getPaymentId())) {
        return WebhookResult.DUPLICATE;
      }
      gateway.refund(payment.id());
      return WebhookResult.REFUNDED;
    }
    if (order.getStatus() == OrderStatus.PENDING) {
      order.recordPayment(payment.id(), "approved");
      order.markAsPaid();
      saveStock(order);
      orderRepository.save(order);
      return WebhookResult.PAID;
    }
    // CANCELLED before the money arrived.
    if (payment.id().equals(order.getPaymentId()) && "refunded".equals(order.getPaymentStatus())) {
      return WebhookResult.DUPLICATE;
    }
    if (order.getCancelReason() == CancelReason.CUSTOMER) {
      log.info("Order {} was cancelled by the customer before payment {} arrived: refunding", order.getId(), payment.id());
      return refundLatePayment(order, payment);
    }
    // The reservation expired or an earlier attempt was rejected: take the stock again if it is still there.
    try {
      order.reopenForLatePayment();
    } catch (InsufficientResourcesException e) {
      log.warn("Order {} paid after expiration and the stock is gone: refunding payment {}", order.getId(), payment.id());
      return refundLatePayment(order, payment);
    }
    order.recordPayment(payment.id(), "approved");
    order.markAsPaid();
    saveStock(order);
    orderRepository.save(order);
    return WebhookResult.PAID_AFTER_EXPIRATION;
  }

  /**
   * Admin: gives the money of a paid order back to the buyer's wallet. The order becomes REFUNDED (stock returns to
   * available if it was not shipped yet). The wallet's own notification arrives later and is a duplicate.
   */
  public void refundOrder(Long orderId) {
    tx.executeWithoutResult(status -> {
      OrderEntity order = orderRepository.findByIdForUpdate(orderId)
          .orElseThrow(() -> new ResourceNotFoundException("Order", orderId));
      if (order.getPaymentId() == null || (order.getStatus() != OrderStatus.PAID
          && order.getStatus() != OrderStatus.SHIPPED && order.getStatus() != OrderStatus.DELIVERED)) {
        throw new IllegalStateException("Only paid, shipped or delivered orders can be refunded");
      }
      gateway.refund(order.getPaymentId());
      order.markAsRefunded();
      order.recordPayment(order.getPaymentId(), "refunded");
      saveStock(order);
      orderRepository.save(order);
      log.info("Order {} refunded by an admin (payment {})", orderId, order.getPaymentId());
    });
  }

  /**
   * Admin: the returned package arrived. The payment goes back to the buyer's wallet and the units back to
   * available stock, all or nothing: if the wallet refuses the refund, the order stays RETURN_APPROVED.
   */
  public void completeReturn(Long orderId) {
    tx.executeWithoutResult(status -> {
      OrderEntity order = orderRepository.findByIdForUpdate(orderId)
          .orElseThrow(() -> new ResourceNotFoundException("Order", orderId));
      securityUtils.assertAdmin();
      order.completeReturn(LocalDateTime.now());
      if (order.getPaymentId() != null) {
        gateway.refund(order.getPaymentId());
        order.recordPayment(order.getPaymentId(), "refunded");
      }
      saveStock(order);
      orderRepository.save(order);
      log.info("Order {} returned and refunded (payment {})", orderId, order.getPaymentId());
    });
  }

  /** Admin: the store's wallet balance and latest sales. */
  public PaymentGateway.MerchantSales sales() {
    return gateway.sales();
  }

  private WebhookResult refundLatePayment(OrderEntity order, PaymentGateway.GatewayPayment payment) {
    gateway.refund(payment.id());
    order.recordPayment(payment.id(), "refunded");
    orderRepository.save(order);
    return WebhookResult.REFUNDED;
  }

  private WebhookResult handleFailed(OrderEntity order, PaymentGateway.GatewayPayment payment) {
    if (order.getStatus() != OrderStatus.PENDING) {
      return WebhookResult.IGNORED;
    }
    order.recordPayment(payment.id(), payment.status());
    order.cancel(CancelReason.PAYMENT_FAILED);
    saveStock(order);
    orderRepository.save(order);
    return WebhookResult.CANCELLED;
  }

  /** Refund or chargeback of the payment that paid the order: the order becomes REFUNDED. */
  private WebhookResult handleRefunded(OrderEntity order, String paymentId, String status) {
    if (!paymentId.equals(order.getPaymentId())) {
      return WebhookResult.IGNORED;
    }
    if (order.getStatus() == OrderStatus.REFUNDED) {
      return WebhookResult.DUPLICATE;
    }
    if (order.getStatus() == OrderStatus.PAID || order.getStatus() == OrderStatus.SHIPPED
        || order.getStatus() == OrderStatus.DELIVERED) {
      order.markAsRefunded();
      saveStock(order);
    }
    // During a return (RETURN_REQUESTED or RETURN_APPROVED) the status stays, so the package can still be received
    // and restocked; recording the refund is enough to take the order out of revenue (SalesMetricsService).
    order.recordPayment(paymentId, status);
    orderRepository.save(order);
    return WebhookResult.REFUNDED;
  }

  private void saveStock(OrderEntity order) {
    for (OrderItemEntity item : order.getItems()) {
      productRepository.save(item.getProduct());
    }
  }

  private static Long parseOrderId(String externalReference) {
    try {
      return externalReference == null ? null : Long.valueOf(externalReference);
    } catch (NumberFormatException e) {
      return null;
    }
  }
}
