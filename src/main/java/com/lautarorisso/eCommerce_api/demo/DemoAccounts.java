package com.lautarorisso.eCommerce_api.demo;

/**
 * Identities of the public sandbox. The admin is one shared account with no known password; every customer
 * demo login creates its own visitor account, so visitors never see each other's cart or orders.
 */
public final class DemoAccounts {

  public static final String ADMIN_EMAIL = "admin@demo.com";
  public static final String VISITOR_EMAIL_DOMAIN = "visitante.demo";
  /** Invented address every visitor starts with, so a demo order can be placed and shipped without typing one. */
  public static final String VISITOR_ADDRESS = "Av. Siempreviva 742, Ciudad de Buenos Aires, Buenos Aires (C1000)";

  private DemoAccounts() {
  }
}
