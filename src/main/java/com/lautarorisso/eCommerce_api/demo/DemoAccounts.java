package com.lautarorisso.eCommerce_api.demo;

/** Fixed identities of the public sandbox accounts. They have no known password: access is only through demo-login. */
public final class DemoAccounts {

  public static final String CUSTOMER_EMAIL = "customer@demo.com";
  public static final String ADMIN_EMAIL = "admin@demo.com";

  private DemoAccounts() {
  }

  public static boolean isDemoAccount(String email) {
    return CUSTOMER_EMAIL.equals(email) || ADMIN_EMAIL.equals(email);
  }
}
