package com.lautarorisso.eCommerce_api.scheduler;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.List;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import com.lautarorisso.eCommerce_api.enums.OrderStatus;
import com.lautarorisso.eCommerce_api.enums.Role;
import com.lautarorisso.eCommerce_api.model.OrderEntity;
import com.lautarorisso.eCommerce_api.model.OrderItemEntity;
import com.lautarorisso.eCommerce_api.model.ProductEntity;
import com.lautarorisso.eCommerce_api.model.UserEntity;
import com.lautarorisso.eCommerce_api.repository.OrderRepository;
import com.lautarorisso.eCommerce_api.repository.ProductRepository;

@ExtendWith(MockitoExtension.class)
class OrderExpirationTaskTest {

  @Mock
  private OrderRepository orderRepository;
  @Mock
  private ProductRepository productRepository;
  @InjectMocks
  private OrderExpirationTask task;

  @Test
  @DisplayName("cancelExpiredOrders - should cancel expired pending orders and restore their stock")
  void cancelExpiredOrders_cancelsAndRestoresStock() {
    var user = new UserEntity("johndoe", "user@example.com", "pass", Role.USER);
    var product = new ProductEntity("Mouse", "Wireless mouse", BigDecimal.valueOf(29.99), 5);
    var order = new OrderEntity(user);
    order.addItem(new OrderItemEntity(order, product, 2, BigDecimal.valueOf(29.99)));
    when(orderRepository.findByStatusAndCreatedAtBefore(eq(OrderStatus.PENDING), any(LocalDateTime.class)))
        .thenReturn(List.of(order));

    task.cancelExpiredOrders();

    assertEquals(OrderStatus.CANCELLED, order.getStatus());
    assertEquals(7, product.getStock());
    verify(productRepository).save(product);
    verify(orderRepository).saveAll(List.of(order));
  }

  @Test
  @DisplayName("cancelExpiredOrders - should do nothing when there are no expired orders")
  void cancelExpiredOrders_withNoExpiredOrders_doesNothing() {
    when(orderRepository.findByStatusAndCreatedAtBefore(eq(OrderStatus.PENDING), any(LocalDateTime.class)))
        .thenReturn(List.of());

    task.cancelExpiredOrders();

    verify(productRepository, never()).save(any());
  }
}
