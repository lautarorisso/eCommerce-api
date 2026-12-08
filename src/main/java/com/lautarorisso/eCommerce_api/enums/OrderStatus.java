package com.lautarorisso.eCommerce_api.enums;

public enum OrderStatus {
  PENDING,
  PAID,
  SHIPPED,
  DELIVERED,
  CANCELLED,
  /** The payment was refunded or charged back after the order was paid. */
  REFUNDED,
  /** The customer asked to send a delivered order back; the store has not answered yet. */
  RETURN_REQUESTED,
  /** The store accepted the return and gave the customer a code to ship the package back. */
  RETURN_APPROVED,
  /** The store received the package back: the money went back to the buyer and the units to stock. */
  RETURNED
}
