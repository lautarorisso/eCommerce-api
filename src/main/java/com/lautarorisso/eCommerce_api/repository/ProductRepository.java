package com.lautarorisso.eCommerce_api.repository;

import java.util.List;
import java.util.Optional;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.JpaSpecificationExecutor;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import com.lautarorisso.eCommerce_api.model.ProductEntity;

public interface ProductRepository extends JpaRepository<ProductEntity, Long>, JpaSpecificationExecutor<ProductEntity> {
  boolean existsByName(String name);

  Optional<ProductEntity> findByDemoKey(String demoKey);

  Optional<ProductEntity> findByName(String name);

  long countByStockLessThanEqual(int stock);

  @Query("select coalesce(sum(p.stock), 0), coalesce(sum(p.reservedStock), 0), coalesce(sum(p.soldStock), 0) from ProductEntity p")
  List<Object[]> stockTotals();

  boolean existsByCategoryId(Long categoryId);

  @Query(value = "SELECT * FROM products WHERE id = :id AND deleted_at IS NOT NULL", nativeQuery = true)
  Optional<ProductEntity> findDeletedById(@Param("id") Long id);
}
