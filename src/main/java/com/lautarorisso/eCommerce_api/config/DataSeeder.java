package com.lautarorisso.eCommerce_api.config;

import java.util.List;

import org.springframework.boot.CommandLineRunner;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

import com.lautarorisso.eCommerce_api.model.CategoryEntity;
import com.lautarorisso.eCommerce_api.repository.CategoryRepository;

import lombok.RequiredArgsConstructor;

@Component
@RequiredArgsConstructor
public class DataSeeder implements CommandLineRunner {

  private final CategoryRepository categoryRepository;

  @Transactional
  @Override
  public void run(String... args) {
    seedCategories();
  }

  private void seedCategories() {
    if (categoryRepository.countIncludingDeleted() > 0) {
      return;
    }
    List<String> defaultCategories = List.of(
        "Electrónica", "Ropa", "Libros", "Hogar y jardín",
        "Deportes", "Comidas y bebidas", "Juguetes", "Salud y belleza");
    categoryRepository.saveAll(defaultCategories.stream()
        .map(CategoryEntity::new)
        .toList());
  }
}
