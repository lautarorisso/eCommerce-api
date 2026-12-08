package com.lautarorisso.eCommerce_api.enums;

public enum OrderStatus {
  PENDING,
  PAID,
  SHIPPED,
  DELIVERED,
  CANCELLED,
  /** The payment was refunded or charged back after the order was paid. */
  REFUNDED
}
