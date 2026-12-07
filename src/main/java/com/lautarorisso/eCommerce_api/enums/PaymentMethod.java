package com.lautarorisso.eCommerce_api.enums;

import java.time.Duration;

/** How the customer intends to pay. Decides how long the stock reservation lasts. */
public enum PaymentMethod {
  CARD(Duration.ofMinutes(15)),
  TRANSFER(Duration.ofHours(24));

  private final Duration reservationTtl;

  PaymentMethod(Duration reservationTtl) {
    this.reservationTtl = reservationTtl;
  }

  public Duration reservationTtl() {
    return reservationTtl;
  }
}
