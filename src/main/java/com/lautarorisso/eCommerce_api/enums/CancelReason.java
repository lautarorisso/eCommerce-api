package com.lautarorisso.eCommerce_api.enums;

/** Why a pending order was cancelled. It decides what happens if a payment arrives afterwards. */
public enum CancelReason {
  /** The customer cancelled it: a later payment is refunded. */
  CUSTOMER,
  /** The stock reservation ran out: a later payment takes the stock again if it is still there. */
  EXPIRED,
  /** The wallet rejected the payment, or the buyer declined it: the stock goes back to available. */
  PAYMENT_FAILED
}
