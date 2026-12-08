package com.lautarorisso.eCommerce_api.payment;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.List;

import com.lautarorisso.eCommerce_api.enums.PaymentMethod;

/** What the API needs from a payment provider. Digital Money House (the wallet) is the only implementation. */
public interface PaymentGateway {

  record Item(String title, int quantity, BigDecimal unitPrice) {
  }

  record PreferenceRequest(Long orderId, List<Item> items, PaymentMethod paymentMethod, LocalDateTime expiresAt) {
  }

  /** A payment waiting for the buyer, and the page where the buyer confirms it. */
  record Preference(String id, String checkoutUrl) {
  }

  /** Status uses the provider-neutral words: pending, approved, rejected, cancelled, refunded, charged_back. */
  record GatewayPayment(String id, String status, String externalReference, BigDecimal amount) {
  }

  record Sale(String paymentId, String status, String externalReference, BigDecimal amount, String paidAt,
      String refundedAt) {
  }

  record MerchantSales(String alias, BigDecimal balance, List<Sale> sales) {
  }

  Preference createPreference(PreferenceRequest request);

  GatewayPayment getPayment(String paymentId);

  void refund(String paymentId);

  MerchantSales sales();
}
