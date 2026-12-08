package com.lautarorisso.eCommerce_api.scheduler;

import java.time.LocalDateTime;

import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

import com.lautarorisso.eCommerce_api.enums.CancelReason;
import com.lautarorisso.eCommerce_api.enums.OrderStatus;
import com.lautarorisso.eCommerce_api.enums.StockStatus;
import com.lautarorisso.eCommerce_api.model.OrderEntity;
import com.lautarorisso.eCommerce_api.model.OrderItemEntity;
import com.lautarorisso.eCommerce_api.repository.OrderRepository;
import com.lautarorisso.eCommerce_api.repository.ProductRepository;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;

/** Gives the stock back when a reservation expires without payment. Safe to run concurrently with payments. */
@Slf4j
@Component
@RequiredArgsConstructor
public class OrderExpirationTask {

  private final OrderRepository orderRepository;
  private final ProductRepository productRepository;

  @Scheduled(cron = "0 * * * * *")
  @Transactional
  public void cancelExpiredOrders() {
    var expired = orderRepository.findByStatusAndStockStatusAndReservationExpiresAtBefore(
        OrderStatus.PENDING, StockStatus.RESERVED, LocalDateTime.now());
    int released = 0;
    for (OrderEntity candidate : expired) {
      // Re-read with a row lock: a payment may have been confirmed since the query ran.
      OrderEntity order = orderRepository.findByIdForUpdate(candidate.getId()).orElse(candidate);
      if (order.getStatus() != OrderStatus.PENDING || !order.isReservationExpired(LocalDateTime.now())) {
        continue;
      }
      order.cancel(CancelReason.EXPIRED);
      for (OrderItemEntity item : order.getItems()) {
        productRepository.save(item.getProduct());
      }
      orderRepository.save(order);
      released++;
    }
    if (released > 0) {
      log.info("Released the reservation of {} expired order(s)", released);
    }
  }
}
