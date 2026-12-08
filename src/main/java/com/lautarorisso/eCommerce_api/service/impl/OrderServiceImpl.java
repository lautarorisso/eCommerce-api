package com.lautarorisso.eCommerce_api.service.impl;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.lautarorisso.eCommerce_api.dto.response.OrderDto;
import com.lautarorisso.eCommerce_api.enums.CancelReason;
import com.lautarorisso.eCommerce_api.enums.OrderStatus;
import com.lautarorisso.eCommerce_api.enums.PaymentMethod;
import com.lautarorisso.eCommerce_api.enums.ReturnReason;
import com.lautarorisso.eCommerce_api.exceptions.InsufficientResourcesException;
import com.lautarorisso.eCommerce_api.exceptions.InvalidOperationException;
import com.lautarorisso.eCommerce_api.exceptions.ResourceNotFoundException;
import com.lautarorisso.eCommerce_api.mapper.OrderMapper;
import com.lautarorisso.eCommerce_api.model.CartEntity;
import com.lautarorisso.eCommerce_api.model.CartItemEntity;
import com.lautarorisso.eCommerce_api.model.OrderEntity;
import com.lautarorisso.eCommerce_api.model.OrderItemEntity;
import com.lautarorisso.eCommerce_api.model.ProductEntity;
import com.lautarorisso.eCommerce_api.repository.CartRepository;
import com.lautarorisso.eCommerce_api.repository.OrderRepository;
import com.lautarorisso.eCommerce_api.repository.ProductRepository;
import com.lautarorisso.eCommerce_api.security.SecurityUtils;
import com.lautarorisso.eCommerce_api.service.OrderService;
import com.lautarorisso.eCommerce_api.specification.OrderSpecification;

import lombok.RequiredArgsConstructor;

@Service
@RequiredArgsConstructor
public class OrderServiceImpl implements OrderService {

  private final CartRepository cartRepository;
  private final OrderRepository orderRepository;
  private final ProductRepository productRepository;
  private final OrderMapper orderMapper;
  private final SecurityUtils securityUtils;

  @Transactional
  @Override
  public OrderDto createOrder(Long cartId, PaymentMethod paymentMethod, String shippingAddress) {
    CartEntity cart = cartRepository.findById(cartId).orElseThrow(() -> new ResourceNotFoundException("Cart", cartId));
    assertAccessOrNotFound(cart.getUser().getId(), "Cart", cartId);
    if (!cart.isActive()) {
      cart.recover(); // abandoned only means inactive; checking out is activity
    }
    if (cart.isEmpty()) {
      throw new InvalidOperationException("Cart is empty");
    }
    OrderEntity order = new OrderEntity(cart.getUser(), shippingAddress);
    // What the customer typed becomes their default for the next order.
    cart.getUser().changeShippingAddress(shippingAddress);
    List<ProductEntity> orderedProducts = new ArrayList<>();
    for (CartItemEntity cartItem : cart.getItems()) {
      ProductEntity product = cartItem.getProduct();
      // Validate price hasn't changed since item was added to cart
      if (cartItem.getUnitPrice().compareTo(product.getUnitPrice()) != 0) {
        throw new InvalidOperationException(
            "Price for product '" + product.getName() + "' has changed. Please update your cart.");
      }
      if (product.getStock() < cartItem.getQuantity()) {
        throw new InsufficientResourcesException(product.getName());
      }
      OrderItemEntity orderItem = new OrderItemEntity(order, cartItem.getProduct(), cartItem.getQuantity(),
          cartItem.getUnitPrice());
      order.addItem(orderItem);
      orderedProducts.add(product);
    }
    order.reserveStock(paymentMethod != null ? paymentMethod : PaymentMethod.CARD);
    cart.clear();
    orderRepository.save(order);
    productRepository.saveAll(orderedProducts);
    return orderMapper.toDto(order);
  }

  @Transactional(readOnly = true)
  @Override
  public Page<OrderDto> getAllOrders(Long userId, OrderStatus status, BigDecimal minTotal, BigDecimal maxTotal,
      Pageable pageable) {
    Long effectiveUserId = userId;
    if (effectiveUserId == null && !securityUtils.isAdmin()) {
      effectiveUserId = securityUtils.getCurrentUserId();
    }
    securityUtils.assertOwnerOrAdmin(effectiveUserId);
    Specification<OrderEntity> spec = Specification
        .where(OrderSpecification.userIdEquals(effectiveUserId))
        .and(OrderSpecification.statusEquals(status))
        .and(OrderSpecification.totalBetween(minTotal, maxTotal));
    return orderRepository.findAll(spec, pageable).map(orderMapper::toDto);
  }

  @Transactional(readOnly = true)
  @Override
  public OrderDto getOrderById(Long orderId) {
    OrderEntity order = orderRepository.findById(orderId)
        .orElseThrow(() -> new ResourceNotFoundException("Order", orderId));
    assertAccessOrNotFound(order.getUser().getId(), "Order", orderId);
    return orderMapper.toDto(order);
  }

  @Transactional
  @Override
  public void cancelOrder(Long orderId) {
    OrderEntity order = orderRepository.findById(orderId)
        .orElseThrow(() -> new ResourceNotFoundException("Order", orderId));
    assertAccessOrNotFound(order.getUser().getId(), "Order", orderId);
    // cancel() moves the reservation back to available stock (once: it is a no-op if already released)
    order.cancel(CancelReason.CUSTOMER);
    List<ProductEntity> products = order.getItems().stream().map(OrderItemEntity::getProduct).distinct().toList();
    productRepository.saveAll(products);
    orderRepository.save(order);
  }

  @Transactional
  @Override
  public OrderDto shipOrder(Long orderId, String addressIfMissing) {
    OrderEntity order = orderRepository.findById(orderId)
        .orElseThrow(() -> new ResourceNotFoundException("Order", orderId));
    securityUtils.assertAdmin();
    // The address the customer gave wins; older orders fall back to the one in their profile.
    String fallback = addressIfMissing != null && !addressIfMissing.isBlank()
        ? addressIfMissing
        : order.getUser().getShippingAddress();
    order.markAsShipped(fallback);
    return orderMapper.toDto(orderRepository.save(order));
  }

  @Transactional
  @Override
  public void deliverOrder(Long orderId) {
    OrderEntity order = orderRepository.findById(orderId)
        .orElseThrow(() -> new ResourceNotFoundException("Order", orderId));
    securityUtils.assertAdmin();
    order.markAsDelivered();
    orderRepository.save(order);
  }

  @Transactional
  @Override
  public OrderDto requestReturn(Long orderId, ReturnReason reason, String comment) {
    OrderEntity order = orderRepository.findById(orderId)
        .orElseThrow(() -> new ResourceNotFoundException("Order", orderId));
    assertAccessOrNotFound(order.getUser().getId(), "Order", orderId);
    order.requestReturn(reason, comment, LocalDateTime.now());
    return orderMapper.toDto(orderRepository.save(order));
  }

  @Transactional
  @Override
  public OrderDto approveReturn(Long orderId) {
    OrderEntity order = orderRepository.findById(orderId)
        .orElseThrow(() -> new ResourceNotFoundException("Order", orderId));
    securityUtils.assertAdmin();
    order.approveReturn();
    return orderMapper.toDto(orderRepository.save(order));
  }

  @Transactional
  @Override
  public OrderDto rejectReturn(Long orderId, String reason) {
    OrderEntity order = orderRepository.findById(orderId)
        .orElseThrow(() -> new ResourceNotFoundException("Order", orderId));
    securityUtils.assertAdmin();
    order.rejectReturn(reason);
    return orderMapper.toDto(orderRepository.save(order));
  }

  private void assertAccessOrNotFound(Long ownerId, String resource, Long id) {
    try {
      securityUtils.assertOwnerOrAdmin(ownerId);
    } catch (AccessDeniedException e) {
      throw new ResourceNotFoundException(resource, id);
    }
  }
}
