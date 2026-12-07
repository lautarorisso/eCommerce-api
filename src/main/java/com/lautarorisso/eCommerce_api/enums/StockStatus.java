package com.lautarorisso.eCommerce_api.enums;

/** Where the stock of an order currently is. Transitions are one-way, so they cannot be applied twice. */
public enum StockStatus {
  NONE,
  RESERVED,
  COMMITTED,
  RELEASED
}
