package com.lautarorisso.eCommerce_api.scheduler;

import java.time.LocalDateTime;

import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

import com.lautarorisso.eCommerce_api.enums.OrderStatus;
import com.lautarorisso.eCommerce_api.model.OrderEntity;
import com.lautarorisso.eCommerce_api.model.OrderItemEntity;
import com.lautarorisso.eCommerce_api.model.ProductEntity;
import com.lautarorisso.eCommerce_api.repository.OrderRepository;
import com.lautarorisso.eCommerce_api.repository.ProductRepository;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;

@Slf4j
@Component
@RequiredArgsConstructor
public class OrderExpirationTask {

  private static final long EXPIRATION_HOURS = 24;

  private final OrderRepository orderRepository;
  private final ProductRepository productRepository;

  @Scheduled(cron = "0 */15 * * * *")
  @Transactional
  public void cancelExpiredOrders() {
    var threshold = LocalDateTime.now().minusHours(EXPIRATION_HOURS);
    var expiredOrders = orderRepository.findByStatusAndCreatedAtBefore(OrderStatus.PENDING, threshold);

    for (OrderEntity order : expiredOrders) {
      order.cancel();
      for (OrderItemEntity item : order.getItems()) {
        ProductEntity product = item.getProduct();
        product.increaseStock(item.getQuantity());
        productRepository.save(product);
      }
    }
    orderRepository.saveAll(expiredOrders);

    if (!expiredOrders.isEmpty()) {
      log.info("Cancelled {} expired pending order(s)", expiredOrders.size());
    }
  }
}
