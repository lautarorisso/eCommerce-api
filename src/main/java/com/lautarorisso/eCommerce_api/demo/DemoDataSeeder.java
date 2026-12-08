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
    seedUsers();
    seedCatalog();
  }

  private void seedUsers() {
    createUserIfMissing("demo-customer", DemoAccounts.CUSTOMER_EMAIL, Role.USER);
    createUserIfMissing("demo-admin", DemoAccounts.ADMIN_EMAIL, Role.ADMIN);
  }

  private void createUserIfMissing(String username, String email, Role role) {
    if (userRepository.existsByEmail(email)) {
      return;
    }
    UserEntity user = userRepository.save(
        new UserEntity(username, email, passwordEncoder.encode(UUID.randomUUID().toString()), role));
    cartRepository.save(new CartEntity(user));
  }

  private void seedCatalog() {
    for (DemoCatalog.Item item : DemoCatalog.ITEMS) {
      if (productRepository.existsByName(item.name())) {
        continue;
      }
      ProductEntity product = new ProductEntity(item.name(), item.description(), item.price(), item.stock());
      product.setImageUrl(item.image());
      CategoryEntity category = categoryRepository.findByName(item.category())
          .orElseGet(() -> categoryRepository.save(new CategoryEntity(item.category())));
      product.changeCategory(category);
      productRepository.save(product);
    }
  }
}
