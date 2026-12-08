package com.lautarorisso.eCommerce_api.repository;

import java.util.Collection;
import java.util.List;

import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import com.lautarorisso.eCommerce_api.enums.OrderStatus;
import com.lautarorisso.eCommerce_api.model.OrderItemEntity;

public interface OrderItemRepository extends JpaRepository<OrderItemEntity, Long> {

  @Query("select i.productName, sum(i.quantity), sum(i.subtotal) from OrderItemEntity i "
      + "where i.order.status in :statuses "
      + "and (i.order.paymentStatus is null or i.order.paymentStatus not in ('refunded', 'charged_back')) "
      + "group by i.productName order by sum(i.quantity) desc")
  List<Object[]> topSellingProducts(@Param("statuses") Collection<OrderStatus> statuses, Pageable pageable);

  boolean existsByProductIdAndOrder_StatusNot(Long productId, OrderStatus status);
}
