package com.lautarorisso.eCommerce_api.payment;

import java.time.LocalDateTime;
import java.util.List;

import org.springframework.security.access.AccessDeniedException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.lautarorisso.eCommerce_api.enums.OrderStatus;
import com.lautarorisso.eCommerce_api.enums.StockStatus;
import com.lautarorisso.eCommerce_api.exceptions.InsufficientResourcesException;
import com.lautarorisso.eCommerce_api.exceptions.ResourceNotFoundException;
import com.lautarorisso.eCommerce_api.model.OrderEntity;
import com.lautarorisso.eCommerce_api.model.OrderItemEntity;
import com.lautarorisso.eCommerce_api.repository.OrderRepository;
import com.lautarorisso.eCommerce_api.repository.ProductRepository;
import com.lautarorisso.eCommerce_api.security.SecurityUtils;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;

@Slf4j
@Service
@RequiredArgsConstructor
public class PaymentService {

  public enum WebhookResult {
    PAID, PAID_AFTER_EXPIRATION, REFUNDED, CANCELLED, RECORDED, DUPLICATE, IGNORED
  }

  @io.swagger.v3.oas.annotations.media.Schema(description = "Mercado Pago checkout for an order")
  public record CheckoutDto(
      @io.swagger.v3.oas.annotations.media.Schema(example = "12") Long orderId,
      @io.swagger.v3.oas.annotations.media.Schema(example = "123456789-abcd-1234-abcd-1234567890ab") String preferenceId,
      @io.swagger.v3.oas.annotations.media.Schema(example = "https://www.mercadopago.com.ar/checkout/v1/redirect?pref_id=123456789-abcd") String checkoutUrl,
      @io.swagger.v3.oas.annotations.media.Schema(description = "Open this one with a test access token", example = "https://sandbox.mercadopago.com.ar/checkout/v1/redirect?pref_id=123456789-abcd") String sandboxCheckoutUrl,
      @io.swagger.v3.oas.annotations.media.Schema(example = "2026-12-07T15:15:00") LocalDateTime reservationExpiresAt) {
  }

  private final OrderRepository orderRepository;
  private final ProductRepository productRepository;
  private final PaymentGateway gateway;
  private final SecurityUtils securityUtils;

  /** Creates the Mercado Pago checkout for a reserved order, after re-checking the reservation. */
  @Transactional
  public CheckoutDto createCheckout(Long orderId) {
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
      order.cancel();
      saveStock(order);
      orderRepository.save(order);
      throw new IllegalStateException("The stock reservation expired and was released. Create a new order");
    }
    for (OrderItemEntity item : order.getItems()) {
      if (item.getProduct().getReservedStock() < item.getQuantity()) {
        throw new IllegalStateException("Reserved stock no longer covers '" + item.getProduct().getName() + "'");
      }
    }
    List<PaymentGateway.Item> items = order.getItems().stream()
        .map(i -> new PaymentGateway.Item(i.getProduct().getName(), i.getQuantity(), i.getUnitPrice()))
        .toList();
    PaymentGateway.Preference preference = gateway.createPreference(new PaymentGateway.PreferenceRequest(
        order.getId(), items, order.getPaymentMethod(), order.getReservationExpiresAt()));
    return new CheckoutDto(order.getId(), preference.id(), preference.checkoutUrl(), preference.sandboxCheckoutUrl(),
        order.getReservationExpiresAt());
  }

  /**
   * Applies a payment notification. The payment is always read back from the provider (the webhook body is not
   * trusted) and the order is row-locked, so repeated or concurrent notifications cannot move stock twice.
   */
  @Transactional
  public WebhookResult processPayment(String paymentId) {
    PaymentGateway.GatewayPayment payment = gateway.getPayment(paymentId);
    Long orderId = parseOrderId(payment.externalReference());
    if (orderId == null) {
      return WebhookResult.IGNORED;
    }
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
        if (paymentId.equals(order.getPaymentId())) {
          order.recordPayment(paymentId, status);
          orderRepository.save(order);
          return WebhookResult.REFUNDED;
        }
        return WebhookResult.IGNORED;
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
      // PAID/SHIPPED/DELIVERED: the same payment again is a duplicate; a different one is charged twice -> refund.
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
    // CANCELLED: the reservation expired (or the order was cancelled) before the money arrived.
    if (payment.id().equals(order.getPaymentId()) && "refunded".equals(order.getPaymentStatus())) {
      return WebhookResult.DUPLICATE;
    }
    try {
      order.reopenForLatePayment();
    } catch (InsufficientResourcesException e) {
      log.warn("Order {} paid after expiration and the stock is gone: refunding payment {}", order.getId(), payment.id());
      gateway.refund(payment.id());
      order.recordPayment(payment.id(), "refunded");
      orderRepository.save(order);
      return WebhookResult.REFUNDED;
    }
    order.recordPayment(payment.id(), "approved");
    order.markAsPaid();
    saveStock(order);
    orderRepository.save(order);
    return WebhookResult.PAID_AFTER_EXPIRATION;
  }

  private WebhookResult handleFailed(OrderEntity order, PaymentGateway.GatewayPayment payment) {
    if (order.getStatus() != OrderStatus.PENDING) {
      return WebhookResult.IGNORED;
    }
    order.recordPayment(payment.id(), payment.status());
    order.cancel();
    saveStock(order);
    orderRepository.save(order);
    return WebhookResult.CANCELLED;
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
