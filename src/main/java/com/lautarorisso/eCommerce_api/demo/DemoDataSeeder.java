package com.lautarorisso.eCommerce_api.demo;

import java.util.UUID;

import org.springframework.boot.CommandLineRunner;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.core.annotation.Order;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

import com.lautarorisso.eCommerce_api.enums.Role;
import com.lautarorisso.eCommerce_api.model.CartEntity;
import com.lautarorisso.eCommerce_api.model.CategoryEntity;
import com.lautarorisso.eCommerce_api.model.ProductEntity;
import com.lautarorisso.eCommerce_api.model.UserEntity;
import com.lautarorisso.eCommerce_api.repository.CartRepository;
import com.lautarorisso.eCommerce_api.repository.CategoryRepository;
import com.lautarorisso.eCommerce_api.repository.ProductRepository;
import com.lautarorisso.eCommerce_api.repository.UserRepository;

import lombok.RequiredArgsConstructor;

/**
 * Creates the sandbox users and catalog when they are missing. Idempotent: safe to run on every start.
 * The demo accounts get a random password nobody knows, so the only way in is POST /api/auth/demo-login.
 */
@Component
@Order(10)
@RequiredArgsConstructor
@ConditionalOnProperty(name = "demo.enabled", havingValue = "true")
public class DemoDataSeeder implements CommandLineRunner {

  private final UserRepository userRepository;
  private final CartRepository cartRepository;
  private final CategoryRepository categoryRepository;
  private final ProductRepository productRepository;
  private final PasswordEncoder passwordEncoder;

  @Transactional
  @Override
  public void run(String... args) {
    seedAdmin();
    seedCatalog();
  }

  private void seedAdmin() {
    if (userRepository.existsByEmail(DemoAccounts.ADMIN_EMAIL)) {
      return;
    }
    UserEntity admin = userRepository.save(new UserEntity("demo-admin", DemoAccounts.ADMIN_EMAIL,
        passwordEncoder.encode(UUID.randomUUID().toString()), Role.ADMIN));
    cartRepository.save(new CartEntity(admin));
  }

  /**
   * Creates what is missing and tags the catalog with its demo keys. A database from before the keys existed
   * is adopted by name the first time.
   */
  private void seedCatalog() {
    for (String name : DemoCatalog.categories()) {
      String key = DemoCatalog.key(name);
      if (categoryRepository.findByDemoKey(key).isPresent()) {
        continue;
      }
      CategoryEntity category = categoryRepository.findByName(name).orElseGet(() -> new CategoryEntity(name));
      category.markAsDemo(key);
      categoryRepository.save(category);
    }
    for (DemoCatalog.Item item : DemoCatalog.ITEMS) {
      String key = DemoCatalog.key(item.name());
      if (productRepository.findByDemoKey(key).isPresent()) {
        continue;
      }
      ProductEntity product = productRepository.findByName(item.name()).orElseGet(() -> {
        ProductEntity created = new ProductEntity(item.name(), item.description(), item.price(), item.stock());
        created.setImageUrl(item.image());
        created.changeCategory(categoryRepository.findByDemoKey(DemoCatalog.key(item.category())).orElseThrow());
        return created;
      });
      product.markAsDemo(key);
      productRepository.save(product);
    }
  }
}
