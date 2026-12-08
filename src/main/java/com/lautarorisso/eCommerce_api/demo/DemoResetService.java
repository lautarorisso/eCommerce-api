package com.lautarorisso.eCommerce_api.demo;

import java.util.ArrayList;
import java.util.List;

import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;

/**
 * Puts the sandbox back to its initial state: no orders, only the two demo users with empty carts,
 * the original catalog with its initial stock (product ids are kept) and nothing else.
 */
@Slf4j
@Service
@RequiredArgsConstructor
@ConditionalOnProperty(name = "demo.enabled", havingValue = "true")
public class DemoResetService {

  private final JdbcTemplate jdbc;
  private final DemoDataSeeder seeder;

  @Transactional
  public void reset() {
    jdbc.update("DELETE FROM order_items");
    jdbc.update("DELETE FROM orders");
    jdbc.update("DELETE FROM cart_items");

    Object[] demoEmails = {DemoAccounts.CUSTOMER_EMAIL, DemoAccounts.ADMIN_EMAIL};
    jdbc.update("DELETE FROM carts WHERE user_id IN (SELECT id FROM users WHERE email NOT IN (?, ?))", demoEmails);
    jdbc.update("DELETE FROM users WHERE email NOT IN (?, ?)", demoEmails);
    jdbc.update("UPDATE users SET deleted_at = NULL WHERE email IN (?, ?)", demoEmails);
    jdbc.update("UPDATE carts SET status = 'ACTIVE', last_activity = CURRENT_TIMESTAMP "
        + "WHERE user_id IN (SELECT id FROM users WHERE email IN (?, ?))", demoEmails);

    jdbc.update("UPDATE categories SET deleted_at = NULL");

    List<String> names = DemoCatalog.ITEMS.stream().map(DemoCatalog.Item::name).toList();
    String placeholders = String.join(", ", names.stream().map(n -> "?").toList());
    jdbc.update("DELETE FROM products WHERE name NOT IN (" + placeholders + ")", names.toArray());
    for (DemoCatalog.Item item : DemoCatalog.ITEMS) {
      List<Object> args = new ArrayList<>(List.of(item.description(), item.price(), item.stock(), item.image(), item.name()));
      jdbc.update("UPDATE products SET description = ?, unit_price = ?, stock = ?, image_url = ?, reserved_stock = 0, sold_stock = 0, "
          + "deleted_at = NULL, version = COALESCE(version, 0) + 1 WHERE name = ?", args.toArray());
    }
    seeder.run();
    log.info("Demo data reset: orders cleared, stock and catalog restored");
  }
}
