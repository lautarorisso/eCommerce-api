package com.lautarorisso.eCommerce_api.payment;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.List;

import com.lautarorisso.eCommerce_api.enums.PaymentMethod;

/** What the API needs from a payment provider. Mercado Pago (sandbox) is the only implementation. */
public interface PaymentGateway {

  record Item(String title, int quantity, BigDecimal unitPrice) {
  }

  record PreferenceRequest(Long orderId, List<Item> items, PaymentMethod paymentMethod, LocalDateTime expiresAt) {
  }

  record Preference(String id, String checkoutUrl, String sandboxCheckoutUrl) {
  }

  record GatewayPayment(String id, String status, String externalReference, BigDecimal amount) {
  }

  Preference createPreference(PreferenceRequest request);

  GatewayPayment getPayment(String paymentId);

  void refund(String paymentId);
}
