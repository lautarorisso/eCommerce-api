package com.lautarorisso.eCommerce_api.repository;

import java.time.LocalDateTime;
import java.util.List;

import java.util.Optional;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.JpaSpecificationExecutor;

import com.lautarorisso.eCommerce_api.enums.OrderStatus;
import com.lautarorisso.eCommerce_api.enums.StockStatus;
import com.lautarorisso.eCommerce_api.model.OrderEntity;

public interface OrderRepository extends JpaRepository<OrderEntity, Long>, JpaSpecificationExecutor<OrderEntity> {
  boolean existsByUserId(Long userId);

  @Query("select o.status, count(o), coalesce(sum(o.totalPrice), 0) from OrderEntity o group by o.status")
  List<Object[]> summarizeByStatus();

  /** Count and total of orders in these statuses whose payment was not refunded or charged back. */
  @Query("select count(o), coalesce(sum(o.totalPrice), 0) from OrderEntity o where o.status in :statuses "
      + "and (o.paymentStatus is null or o.paymentStatus not in ('refunded', 'charged_back'))")
  List<Object[]> summarizeCollected(@Param("statuses") java.util.Collection<OrderStatus> statuses);

  List<OrderEntity> findByStatusAndStockStatusAndReservationExpiresAtBefore(
      OrderStatus status, StockStatus stockStatus, LocalDateTime threshold);

  /** Row lock: serialises webhooks, payments and expirations that touch the same order. */
  @Lock(LockModeType.PESSIMISTIC_WRITE)
  @Query("select o from OrderEntity o where o.id = :id")
  Optional<OrderEntity> findByIdForUpdate(@Param("id") Long id);
}
