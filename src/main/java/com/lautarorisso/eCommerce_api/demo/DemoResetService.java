package com.lautarorisso.eCommerce_api.demo;

import java.util.List;
import java.util.Map;

import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;

/**
 * Puts the sandbox back to its initial state: no orders, only the demo admin with an empty cart,
 * the original catalog with its initial stock (product ids are kept) and nothing else.
 */
@Slf4j
@Service
@RequiredArgsConstructor
@ConditionalOnProperty(name = "demo.enabled", havingValue = "true")
public class DemoResetService {

  private final JdbcTemplate jdbc;
  // For the IN lists: the driver binds each key, so the SQL text never depends on the data.
  private final NamedParameterJdbcTemplate named;
  private final DemoDataSeeder seeder;

  /**
   * Everything the sandbox catalog owns is found by its demo key, so renames, deletions and re-created
   * products with the same name cannot make the reset fail. Rows without a key were created by visitors.
   */
  @Transactional
  public void reset() {
    jdbc.update("DELETE FROM order_items");
    jdbc.update("DELETE FROM orders");
    jdbc.update("DELETE FROM cart_items");

    // Only the demo admin survives; visitors and anyone registered through the API are removed.
    jdbc.update("DELETE FROM carts WHERE user_id IN (SELECT id FROM users WHERE email <> ?)", DemoAccounts.ADMIN_EMAIL);
    jdbc.update("DELETE FROM users WHERE email <> ?", DemoAccounts.ADMIN_EMAIL);
    jdbc.update("UPDATE users SET deleted_at = NULL WHERE email = ?", DemoAccounts.ADMIN_EMAIL);
    jdbc.update("UPDATE carts SET status = 'ACTIVE', last_activity = CURRENT_TIMESTAMP");

    List<String> productKeys = DemoCatalog.ITEMS.stream().map(i -> DemoCatalog.key(i.name())).toList();
    List<String> categoryKeys = DemoCatalog.categories().stream().map(DemoCatalog::key).toList();

    // 1. Products created by visitors (or dropped from the catalog) go away.
    named.update("DELETE FROM products WHERE demo_key IS NULL OR demo_key NOT IN (:keys)", Map.of("keys", productKeys));

    // 2. Temporary unique names, so restoring the real names below never collides with a visitor's rename.
    jdbc.update("UPDATE products SET name = CONCAT('demo-reset-', id)");
    jdbc.update("UPDATE categories SET name = CONCAT('demo-reset-', id) WHERE demo_key IS NOT NULL");

    // 3. Catalog products back in their own category, then visitor categories can be removed.
    for (DemoCatalog.Item item : DemoCatalog.ITEMS) {
      jdbc.update("UPDATE products SET category_id = (SELECT id FROM categories WHERE demo_key = ?) WHERE demo_key = ?",
          DemoCatalog.key(item.category()), DemoCatalog.key(item.name()));
    }
    named.update("DELETE FROM categories WHERE demo_key IS NULL OR demo_key NOT IN (:keys)",
        Map.of("keys", categoryKeys));

    // 4. Original names, prices, stock and images.
    for (String name : DemoCatalog.categories()) {
      jdbc.update("UPDATE categories SET name = ?, deleted_at = NULL, version = COALESCE(version, 0) + 1 WHERE demo_key = ?",
          name, DemoCatalog.key(name));
    }
    for (DemoCatalog.Item item : DemoCatalog.ITEMS) {
      jdbc.update("UPDATE products SET name = ?, description = ?, unit_price = ?, stock = ?, image_url = ?, "
          + "reserved_stock = 0, sold_stock = 0, deleted_at = NULL, version = COALESCE(version, 0) + 1 WHERE demo_key = ?",
          item.name(), item.description(), item.price(), item.stock(), item.image(), DemoCatalog.key(item.name()));
    }
    seeder.run();
    log.info("Demo data reset: orders cleared, stock and catalog restored");
  }
}
