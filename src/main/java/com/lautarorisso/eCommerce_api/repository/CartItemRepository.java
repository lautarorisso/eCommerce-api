package com.lautarorisso.eCommerce_api.repository;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import com.lautarorisso.eCommerce_api.model.CartItemEntity;

public interface CartItemRepository extends JpaRepository<CartItemEntity, Long> {

  @Modifying
  @Query("DELETE FROM CartItemEntity ci WHERE ci.product.id = :productId")
  void deleteByProductId(@Param("productId") Long productId);
}
