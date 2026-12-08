package com.lautarorisso.eCommerce_api.payment;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.Optional;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.mockito.junit.jupiter.MockitoSettings;
import org.mockito.quality.Strictness;
import org.springframework.test.util.ReflectionTestUtils;

import com.lautarorisso.eCommerce_api.enums.OrderStatus;
import com.lautarorisso.eCommerce_api.enums.PaymentMethod;
import com.lautarorisso.eCommerce_api.enums.Role;
import com.lautarorisso.eCommerce_api.enums.StockStatus;
import com.lautarorisso.eCommerce_api.model.OrderEntity;
import com.lautarorisso.eCommerce_api.model.OrderItemEntity;
import com.lautarorisso.eCommerce_api.model.ProductEntity;
import com.lautarorisso.eCommerce_api.model.UserEntity;
import com.lautarorisso.eCommerce_api.payment.PaymentService.WebhookResult;
import com.lautarorisso.eCommerce_api.repository.OrderRepository;
import com.lautarorisso.eCommerce_api.repository.ProductRepository;
import com.lautarorisso.eCommerce_api.security.SecurityUtils;

@ExtendWith(MockitoExtension.class)
@MockitoSettings(strictness = Strictness.LENIENT)
class PaymentServiceTest {

  @Mock
  private OrderRepository orderRepository;
  @Mock
  private ProductRepository productRepository;
  @Mock
  private PaymentGateway gateway;
  @Mock
  private SecurityUtils securityUtils;
  @Mock
  private org.springframework.transaction.PlatformTransactionManager transactionManager;
  @InjectMocks
  private PaymentService service;

  private ProductEntity product;
  private OrderEntity order;

  @BeforeEach
  void setUp() {
    product = new ProductEntity("Mouse", "Wireless mouse", BigDecimal.valueOf(10), 10);
    order = new OrderEntity(new UserEntity("john", "john@example.com", "pass", Role.USER), "Calle 123");
    order.addItem(new OrderItemEntity(order, product, 3, BigDecimal.valueOf(10)));
    order.reserveStock(PaymentMethod.CARD);
    ReflectionTestUtils.setField(order, "id", 7L);
    when(orderRepository.findByIdForUpdate(7L)).thenReturn(Optional.of(order));
  }

  private void paymentIs(String id, String status, String amount) {
    when(gateway.getPayment(id)).thenReturn(
        new PaymentGateway.GatewayPayment(id, status, "7", new BigDecimal(amount)));
  }

  @Test
  @DisplayName("approved payment: order PAID and reserved stock becomes sold")
  void approved_paysOrderAndSellsStock() {
    paymentIs("100", "approved", "30.00");

    assertEquals(WebhookResult.PAID, service.processPayment("100"));

    assertEquals(OrderStatus.PAID, order.getStatus());
    assertEquals(StockStatus.COMMITTED, order.getStockStatus());
    assertEquals(7, product.getStock());
    assertEquals(0, product.getReservedStock());
    assertEquals(3, product.getSoldStock());
    assertEquals("100", order.getPaymentId());
  }

  @Test
  @DisplayName("the same approved webhook twice does not sell the stock twice")
  void approved_twice_isIdempotent() {
    paymentIs("100", "approved", "30.00");

    service.processPayment("100");
    WebhookResult second = service.processPayment("100");

    assertEquals(WebhookResult.DUPLICATE, second);
    assertEquals(7, product.getStock());
    assertEquals(3, product.getSoldStock());
    verify(gateway, never()).refund(any());
  }

  @Test
  @DisplayName("a second, different approved payment for a paid order is refunded")
  void approved_secondPayment_isRefunded() {
    paymentIs("100", "approved", "30.00");
    paymentIs("101", "approved", "30.00");
    service.processPayment("100");

    assertEquals(WebhookResult.REFUNDED, service.processPayment("101"));

    verify(gateway).refund("101");
    assertEquals(3, product.getSoldStock());
  }

  @Test
  @DisplayName("rejected payment: order cancelled and stock goes back to available")
  void rejected_releasesStock() {
    paymentIs("100", "rejected", "30.00");

    assertEquals(WebhookResult.CANCELLED, service.processPayment("100"));

    assertEquals(OrderStatus.CANCELLED, order.getStatus());
    assertEquals(10, product.getStock());
    assertEquals(0, product.getReservedStock());
  }

  @Test
  @DisplayName("rejected webhook repeated (or after expiration) does not add stock twice")
  void rejected_twice_isIdempotent() {
    paymentIs("100", "rejected", "30.00");

    service.processPayment("100");
    WebhookResult second = service.processPayment("100");

    assertEquals(WebhookResult.IGNORED, second);
    assertEquals(10, product.getStock());
  }

  @Test
  @DisplayName("pending payment keeps the reservation and records the status")
  void pending_keepsReservation() {
    paymentIs("100", "in_process", "30.00");

    assertEquals(WebhookResult.RECORDED, service.processPayment("100"));

    assertEquals(OrderStatus.PENDING, order.getStatus());
    assertEquals(3, product.getReservedStock());
    assertEquals("in_process", order.getPaymentStatus());
  }

  @Test
  @DisplayName("approved after the reservation expired: stock is taken again and the order is paid")
  void approvedAfterExpiration_withStock_pays() {
    order.cancel(com.lautarorisso.eCommerce_api.enums.CancelReason.EXPIRED);
    paymentIs("100", "approved", "30.00");

    assertEquals(WebhookResult.PAID_AFTER_EXPIRATION, service.processPayment("100"));

    assertEquals(OrderStatus.PAID, order.getStatus());
    assertEquals(7, product.getStock());
    assertEquals(3, product.getSoldStock());
  }

  @Test
  @DisplayName("approved after expiration with no stock left: payment refunded, stock untouched")
  void approvedAfterExpiration_withoutStock_refunds() {
    order.cancel(com.lautarorisso.eCommerce_api.enums.CancelReason.EXPIRED);
    product.reserve(10); // another customer reserved everything
    paymentIs("100", "approved", "30.00");

    assertEquals(WebhookResult.REFUNDED, service.processPayment("100"));

    verify(gateway).refund("100");
    assertEquals(OrderStatus.CANCELLED, order.getStatus());
    assertEquals(0, product.getStock());
    assertEquals(10, product.getReservedStock());
  }

  @Test
  @DisplayName("approved after the customer cancelled: the payment is refunded and the order stays cancelled")
  void approvedAfterCustomerCancel_refunds() {
    order.cancel(com.lautarorisso.eCommerce_api.enums.CancelReason.CUSTOMER);
    paymentIs("100", "approved", "30.00");

    assertEquals(WebhookResult.REFUNDED, service.processPayment("100"));

    verify(gateway).refund("100");
    assertEquals(OrderStatus.CANCELLED, order.getStatus());
    assertEquals(10, product.getStock());
    assertEquals(0, product.getSoldStock());
    // The same notification again does not refund twice.
    assertEquals(WebhookResult.DUPLICATE, service.processPayment("100"));
    verify(gateway, org.mockito.Mockito.times(1)).refund("100");
  }

  @Test
  @DisplayName("approved after a rejected attempt: the buyer retried, the order is paid")
  void approvedAfterRejection_pays() {
    paymentIs("99", "rejected", "30.00");
    service.processPayment("99");
    paymentIs("100", "approved", "30.00");

    assertEquals(WebhookResult.PAID_AFTER_EXPIRATION, service.processPayment("100"));

    assertEquals(OrderStatus.PAID, order.getStatus());
    assertEquals(3, product.getSoldStock());
  }

  @Test
  @DisplayName("refund of a paid, unshipped order: order REFUNDED and units back to available")
  void refundedBeforeShipping_returnsStock() {
    paymentIs("100", "approved", "30.00");
    service.processPayment("100");
    paymentIs("100", "refunded", "30.00");

    assertEquals(WebhookResult.REFUNDED, service.processPayment("100"));

    assertEquals(OrderStatus.REFUNDED, order.getStatus());
    assertEquals(10, product.getStock());
    assertEquals(0, product.getSoldStock());
    assertEquals(WebhookResult.DUPLICATE, service.processPayment("100"));
    assertEquals(10, product.getStock());
  }

  @Test
  @DisplayName("admin refund of a paid order: money back to the wallet, order REFUNDED, units available again")
  void adminRefund_returnsMoneyAndStock() {
    paymentIs("100", "approved", "30.00");
    service.processPayment("100");

    service.refundOrder(7L);

    verify(gateway).refund("100");
    assertEquals(OrderStatus.REFUNDED, order.getStatus());
    assertEquals("refunded", order.getPaymentStatus());
    assertEquals(10, product.getStock());
  }

  @Test
  @DisplayName("admin refund of an unpaid order is refused and nothing is refunded")
  void adminRefund_ofPendingOrder_isRefused() {
    assertThrows(IllegalStateException.class, () -> service.refundOrder(7L));
    verify(gateway, never()).refund(any());
  }

  @Test
  @DisplayName("received return: payment refunded to the wallet, units back to available, order RETURNED")
  void receivedReturn_refundsAndRestocks() {
    paymentIs("100", "approved", "30.00");
    service.processPayment("100");
    order.markAsShipped();
    order.markAsDelivered();
    order.requestReturn(com.lautarorisso.eCommerce_api.enums.ReturnReason.DAMAGED, null, java.time.LocalDateTime.now());
    order.approveReturn();

    service.completeReturn(7L);

    verify(gateway).refund("100");
    assertEquals(OrderStatus.RETURNED, order.getStatus());
    assertEquals("refunded", order.getPaymentStatus());
    assertEquals(10, product.getStock());
    assertEquals(0, product.getSoldStock());
  }

  @Test
  @DisplayName("a return that is not approved yet cannot be received, and nothing is refunded")
  void receive_beforeApproval_isRefused() {
    paymentIs("100", "approved", "30.00");
    service.processPayment("100");
    assertThrows(IllegalStateException.class, () -> service.completeReturn(7L));
    verify(gateway, never()).refund(any());
  }

  @Test
  @DisplayName("chargeback of a shipped order: order REFUNDED, stock stays sold")
  void chargebackAfterShipping_keepsStockSold() {
    paymentIs("100", "approved", "30.00");
    service.processPayment("100");
    order.markAsShipped();
    paymentIs("100", "charged_back", "30.00");

    assertEquals(WebhookResult.REFUNDED, service.processPayment("100"));

    assertEquals(OrderStatus.REFUNDED, order.getStatus());
    assertEquals(3, product.getSoldStock());
    assertEquals(7, product.getStock());
  }

  @Test
  @DisplayName("approved payment with a different amount is ignored")
  void approved_withWrongAmount_isIgnored() {
    paymentIs("100", "approved", "1.00");

    assertEquals(WebhookResult.IGNORED, service.processPayment("100"));

    assertEquals(OrderStatus.PENDING, order.getStatus());
    assertEquals(3, product.getReservedStock());
  }

  @Test
  @DisplayName("payment for an unknown order is ignored")
  void unknownOrder_isIgnored() {
    when(gateway.getPayment("100")).thenReturn(
        new PaymentGateway.GatewayPayment("100", "approved", "999", BigDecimal.TEN));
    when(orderRepository.findByIdForUpdate(999L)).thenReturn(Optional.empty());

    assertEquals(WebhookResult.IGNORED, service.processPayment("100"));
  }

  @Test
  @DisplayName("checkout re-validates the reservation: an expired one is released and refused")
  void checkout_withExpiredReservation_releasesAndFails() {
    ReflectionTestUtils.setField(order, "reservationExpiresAt", LocalDateTime.now().minusMinutes(1));

    assertThrows(IllegalStateException.class, () -> service.createCheckout(7L));

    assertEquals(OrderStatus.CANCELLED, order.getStatus());
    assertEquals(10, product.getStock());
    verify(gateway, never()).createPreference(any());
  }

  @Test
  @DisplayName("checkout for a valid reservation returns the wallet's payment page")
  void checkout_withValidReservation_createsPreference() {
    when(gateway.createPreference(any())).thenReturn(
        new PaymentGateway.Preference("pay-1", "https://wallet/pagar/pay-1"));

    var result = service.createCheckout(7L);

    assertEquals("pay-1", result.paymentId());
    assertEquals("https://wallet/pagar/pay-1", result.checkoutUrl());
    assertEquals(3, product.getReservedStock());
  }

  @Test
  @DisplayName("webhook signature: valid, tampered and missing")
  void webhookSignature() {
    String sig = WebhookSignature.sign("secret", "req-1", "ABC123", "1700000000");
    String header = "ts=1700000000,v1=" + sig;

    assertTrue(WebhookSignature.isValid("secret", header, "req-1", "abc123"));
    assertFalse(WebhookSignature.isValid("secret", header, "req-2", "abc123"));
    assertFalse(WebhookSignature.isValid("other", header, "req-1", "abc123"));
    assertFalse(WebhookSignature.isValid("secret", null, "req-1", "abc123"));
  }
}
