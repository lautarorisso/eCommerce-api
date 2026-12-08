package com.lautarorisso.eCommerce_api.service;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

import java.math.BigDecimal;
import java.util.Optional;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.test.util.ReflectionTestUtils;

import com.lautarorisso.eCommerce_api.dto.response.OrderDto;
import com.lautarorisso.eCommerce_api.enums.OrderStatus;
import com.lautarorisso.eCommerce_api.enums.ReturnReason;
import com.lautarorisso.eCommerce_api.enums.PaymentMethod;
import com.lautarorisso.eCommerce_api.exceptions.InsufficientResourcesException;
import com.lautarorisso.eCommerce_api.exceptions.InvalidOperationException;
import com.lautarorisso.eCommerce_api.mapper.OrderMapper;
import com.lautarorisso.eCommerce_api.model.CartEntity;
import com.lautarorisso.eCommerce_api.model.CartItemEntity;
import com.lautarorisso.eCommerce_api.model.OrderEntity;
import com.lautarorisso.eCommerce_api.model.ProductEntity;
import com.lautarorisso.eCommerce_api.model.UserEntity;
import com.lautarorisso.eCommerce_api.repository.CartRepository;
import com.lautarorisso.eCommerce_api.repository.OrderRepository;
import com.lautarorisso.eCommerce_api.repository.ProductRepository;
import com.lautarorisso.eCommerce_api.security.SecurityUtils;
import com.lautarorisso.eCommerce_api.service.impl.OrderServiceImpl;

@ExtendWith(MockitoExtension.class)
class OrderServiceTest {

  @Mock
  private CartRepository cartRepository;

  @Mock
  private OrderRepository orderRepository;

  @Mock
  private ProductRepository productRepository;

  @Mock
  private OrderMapper orderMapper;

  @Mock
  private SecurityUtils securityUtils;

  @InjectMocks
  private OrderServiceImpl orderService;

  private UserEntity user;
  private ProductEntity product;
  private OrderDto orderDto;

  @BeforeEach
  void setUp() {
    user = new UserEntity("johndoe", "user@example.com", "pass",
        com.lautarorisso.eCommerce_api.enums.Role.USER);
    ReflectionTestUtils.setField(user, "id", 1L);

    product = new ProductEntity("Mouse", "Wireless mouse", BigDecimal.valueOf(29.99), 100);

    orderDto = new OrderDto(1L, java.util.List.of(), BigDecimal.valueOf(59.98), OrderStatus.PENDING, null, 1L, null, null, null, null, null, null, null, null, null, null, null, null, null, null, null);
  }

  @Test
  @DisplayName("createOrder - should create order from cart")
  void createOrder_withValidCart_createsOrder() {
    var cart = new CartEntity(user);
    var item = new CartItemEntity(cart, product, 2, product.getUnitPrice());
    cart.addItem(item);

    when(cartRepository.findById(1L)).thenReturn(Optional.of(cart));
    doNothing().when(securityUtils).assertOwnerOrAdmin(anyLong());
    when(orderRepository.save(any())).thenAnswer(inv -> inv.getArgument(0));
    when(orderMapper.toDto(any())).thenReturn(orderDto);

    var result = orderService.createOrder(1L, PaymentMethod.CARD, "Calle Falsa 123");

    assertNotNull(result);
    assertEquals(0, cart.getItems().size());
    assertEquals("Calle Falsa 123", user.getShippingAddress());
    verify(orderRepository).save(any());
  }

  @Test
  @DisplayName("createOrder - should throw InvalidOperationException when cart is empty")
  void createOrder_withEmptyCart_throwsException() {
    var cart = new CartEntity(user);

    when(cartRepository.findById(1L)).thenReturn(Optional.of(cart));
    doNothing().when(securityUtils).assertOwnerOrAdmin(anyLong());

    assertThrows(InvalidOperationException.class, () -> orderService.createOrder(1L, PaymentMethod.CARD, "Calle Falsa 123"));
    verify(orderRepository, never()).save(any());
  }

  @Test
  @DisplayName("createOrder - should throw InvalidOperationException when product price changed after adding to cart")
  void createOrder_withPriceChangedAfterCart_throwsException() {
    var product = new ProductEntity("Mouse", "Wireless mouse", BigDecimal.valueOf(29.99), 10);
    var cart = new CartEntity(user);
    // Add item with current price (29.99)
    var item = new CartItemEntity(cart, product, 2, product.getUnitPrice());
    cart.addItem(item);

    // Simulate admin price change after item was added to cart
    product.updatePrice(BigDecimal.valueOf(39.99));

    when(cartRepository.findById(1L)).thenReturn(Optional.of(cart));
    doNothing().when(securityUtils).assertOwnerOrAdmin(anyLong());

    assertThrows(InvalidOperationException.class, () -> orderService.createOrder(1L, PaymentMethod.CARD, "Calle Falsa 123"));
    verify(orderRepository, never()).save(any());
  }

  @Test
  @DisplayName("createOrder - should throw InsufficientResourcesException when stock is insufficient")
  void createOrder_withInsufficientStock_throwsException() {
    var lowStockProduct = new ProductEntity("Mouse", "Wireless mouse", BigDecimal.valueOf(29.99), 1);
    var cart = new CartEntity(user);
    var item = new CartItemEntity(cart, lowStockProduct, 5, lowStockProduct.getUnitPrice());
    cart.addItem(item);

    when(cartRepository.findById(1L)).thenReturn(Optional.of(cart));
    doNothing().when(securityUtils).assertOwnerOrAdmin(anyLong());

    assertThrows(InsufficientResourcesException.class, () -> orderService.createOrder(1L, PaymentMethod.CARD, "Calle Falsa 123"));
    verify(orderRepository, never()).save(any());
  }

  @Test
  @DisplayName("shipOrder - ships to the customer's address with a generated tracking number")
  void shipOrder_whenPaid_generatesTracking() {
    var order = paidOrder();

    when(orderRepository.findById(1L)).thenReturn(Optional.of(order));
    when(orderRepository.save(any())).thenAnswer(inv -> inv.getArgument(0));
    doNothing().when(securityUtils).assertAdmin();

    orderService.shipOrder(1L, null);

    assertEquals(OrderStatus.SHIPPED, order.getStatus());
    assertEquals("Calle Falsa 123", order.getShippingAddress());
    assertTrue(order.getTrackingNumber().matches("MOS-[A-Z0-9]{10}"));
    assertNotNull(order.getShippedAt());
    verify(orderRepository).save(order);
  }

  @Test
  @DisplayName("shipOrder - should reject shipping a pending order")
  void shipOrder_whenPending_throwsException() {
    var order = new OrderEntity(user, "Calle Falsa 123");

    when(orderRepository.findById(1L)).thenReturn(Optional.of(order));
    doNothing().when(securityUtils).assertAdmin();

    assertThrows(IllegalStateException.class, () -> orderService.shipOrder(1L, null));
    verify(orderRepository, never()).save(any());
  }

  @Test
  @DisplayName("shipOrder - an order without its own address ships to the customer's profile address")
  void shipOrder_fallsBackToProfileAddress() {
    var older = new OrderEntity(user);
    older.markAsPaid();
    user.changeShippingAddress("Mitre 10, Rosario");

    when(orderRepository.findById(1L)).thenReturn(Optional.of(older));
    when(orderRepository.save(any())).thenAnswer(inv -> inv.getArgument(0));
    doNothing().when(securityUtils).assertAdmin();

    orderService.shipOrder(1L, null);

    assertEquals("Mitre 10, Rosario", older.getShippingAddress());
    assertEquals(OrderStatus.SHIPPED, older.getStatus());
  }

  @Test
  @DisplayName("shipOrder - without any address it fails and the order stays paid")
  void shipOrder_withoutAnyAddress_fails() {
    var older = new OrderEntity(user);
    older.markAsPaid();

    when(orderRepository.findById(1L)).thenReturn(Optional.of(older));
    doNothing().when(securityUtils).assertAdmin();

    assertThrows(IllegalArgumentException.class, () -> orderService.shipOrder(1L, null));
    assertEquals(OrderStatus.PAID, older.getStatus());
  }

  @Test
  @DisplayName("an order placed before customers gave their address ships only with one; a given address wins")
  void shipOrder_olderOrderWithoutAddress() {
    var older = new OrderEntity(user);
    older.markAsPaid();
    assertThrows(IllegalArgumentException.class, older::markAsShipped);
    older.markAsShipped("Belgrano 455, Rosario");
    assertEquals("Belgrano 455, Rosario", older.getShippingAddress());

    var current = paidOrder();
    current.markAsShipped("Otra dirección");
    assertEquals("Calle Falsa 123", current.getShippingAddress());
  }

  @Test
  @DisplayName("an order needs a shipping address")
  void order_withBlankAddress_isRejected() {
    assertThrows(IllegalArgumentException.class, () -> new OrderEntity(user, "  "));
  }

  @Test
  @DisplayName("return: requested, approved with a code, received with stock back; one request per order")
  void returnFlow() {
    var order = paidOrder();
    order.markAsShipped();
    order.markAsDelivered();
    when(orderRepository.findById(1L)).thenReturn(Optional.of(order));
    when(orderRepository.save(any())).thenAnswer(inv -> inv.getArgument(0));
    doNothing().when(securityUtils).assertOwnerOrAdmin(anyLong());
    doNothing().when(securityUtils).assertAdmin();

    orderService.requestReturn(1L, ReturnReason.DAMAGED, "Llegó roto");
    assertEquals(OrderStatus.RETURN_REQUESTED, order.getStatus());
    assertEquals("Llegó roto", order.getReturnComment());

    orderService.approveReturn(1L);
    assertEquals(OrderStatus.RETURN_APPROVED, order.getStatus());
    assertTrue(order.getReturnTrackingNumber().matches("DEV-[A-Z0-9]{10}"));

    order.completeReturn(java.time.LocalDateTime.now());
    assertEquals(OrderStatus.RETURNED, order.getStatus());
    assertThrows(IllegalStateException.class, () -> order.requestReturn(ReturnReason.OTHER, null,
        java.time.LocalDateTime.now()));
  }

  @Test
  @DisplayName("return: rejected keeps the order delivered and cannot be asked again; window is 30 days")
  void returnRejectedAndWindow() {
    var order = paidOrder();
    order.markAsShipped();
    order.markAsDelivered();
    when(orderRepository.findById(1L)).thenReturn(Optional.of(order));
    when(orderRepository.save(any())).thenAnswer(inv -> inv.getArgument(0));
    doNothing().when(securityUtils).assertOwnerOrAdmin(anyLong());
    doNothing().when(securityUtils).assertAdmin();

    orderService.requestReturn(1L, ReturnReason.CHANGED_MIND, null);
    orderService.rejectReturn(1L, "Se usó el producto");
    assertEquals(OrderStatus.DELIVERED, order.getStatus());
    assertEquals("Se usó el producto", order.getReturnRejectionReason());
    assertThrows(IllegalStateException.class, () -> orderService.requestReturn(1L, ReturnReason.OTHER, null));

    var late = paidOrder();
    late.markAsShipped();
    late.markAsDelivered();
    assertThrows(IllegalStateException.class, () -> late.requestReturn(ReturnReason.DAMAGED, null,
        java.time.LocalDateTime.now().plusDays(31)));
    var notDelivered = paidOrder();
    assertThrows(IllegalStateException.class, () -> notDelivered.requestReturn(ReturnReason.DAMAGED, null,
        java.time.LocalDateTime.now()));
  }

  @Test
  @DisplayName("deliverOrder - should deliver a shipped order")
  void deliverOrder_whenShipped_marksAsDelivered() {
    var order = paidOrder();
    order.markAsShipped();

    when(orderRepository.findById(1L)).thenReturn(Optional.of(order));
    doNothing().when(securityUtils).assertAdmin();

    orderService.deliverOrder(1L);

    assertEquals(OrderStatus.DELIVERED, order.getStatus());
    verify(orderRepository).save(order);
  }

  @Test
  @DisplayName("deliverOrder - should reject delivering a paid but not shipped order")
  void deliverOrder_whenPaid_throwsException() {
    var order = paidOrder();

    when(orderRepository.findById(1L)).thenReturn(Optional.of(order));
    doNothing().when(securityUtils).assertAdmin();

    assertThrows(IllegalStateException.class, () -> orderService.deliverOrder(1L));
    verify(orderRepository, never()).save(any());
  }

  private OrderEntity paidOrder() {
    var order = new OrderEntity(user, "Calle Falsa 123");
    order.markAsPaid();
    return order;
  }

  @Test
  @DisplayName("cancelOrder - should cancel a pending order")
  void cancelOrder_whenPending_cancelsSuccessfully() {
    var order = new OrderEntity(user);

    when(orderRepository.findById(1L)).thenReturn(Optional.of(order));
    doNothing().when(securityUtils).assertOwnerOrAdmin(anyLong());

    orderService.cancelOrder(1L);

    assertEquals(OrderStatus.CANCELLED, order.getStatus());
    verify(orderRepository).save(order);
  }

  @Test
  @DisplayName("getOrderById - should return order when found")
  void getOrderById_whenFound_returnsOrder() {
    var order = new OrderEntity(user);

    when(orderRepository.findById(1L)).thenReturn(Optional.of(order));
    doNothing().when(securityUtils).assertOwnerOrAdmin(anyLong());
    when(orderMapper.toDto(order)).thenReturn(orderDto);

    var result = orderService.getOrderById(1L);

    assertNotNull(result);
    assertEquals(OrderStatus.PENDING, result.status());
  }

  @Test
  @DisplayName("createOrder - should decrease stock from products when creating order")
  void createOrder_withProducts_decreasesStock() {
    var product = new ProductEntity("Mouse", "Wireless mouse", BigDecimal.valueOf(29.99), 10);
    var cart = new CartEntity(user);
    var item = new CartItemEntity(cart, product, 2, product.getUnitPrice());
    cart.addItem(item);

    when(cartRepository.findById(1L)).thenReturn(Optional.of(cart));
    doNothing().when(securityUtils).assertOwnerOrAdmin(anyLong());
    when(orderRepository.save(any())).thenAnswer(inv -> inv.getArgument(0));
    when(productRepository.saveAll(any())).thenAnswer(inv -> inv.getArgument(0));
    when(orderMapper.toDto(any())).thenReturn(orderDto);

    orderService.createOrder(1L, PaymentMethod.CARD, "Calle Falsa 123");

    assertEquals(8, product.getStock());
    verify(productRepository).saveAll(any());
  }

  @Test
  @DisplayName("cancelOrder - should restore stock when canceling a pending order")
  void cancelOrder_whenPending_restoresStock() {
    var product = new ProductEntity("Mouse", "Wireless mouse", BigDecimal.valueOf(29.99), 10);
    var order = new OrderEntity(user);
    order.addItem(new com.lautarorisso.eCommerce_api.model.OrderItemEntity(order, product, 2, BigDecimal.valueOf(29.99)));
    order.reserveStock(com.lautarorisso.eCommerce_api.enums.PaymentMethod.CARD);
    assertEquals(8, product.getStock());

    when(orderRepository.findById(1L)).thenReturn(Optional.of(order));
    doNothing().when(securityUtils).assertOwnerOrAdmin(anyLong());
    when(orderRepository.save(any())).thenAnswer(inv -> inv.getArgument(0));
    when(productRepository.saveAll(any())).thenAnswer(inv -> inv.getArgument(0));

    orderService.cancelOrder(1L);

    assertEquals(OrderStatus.CANCELLED, order.getStatus());
    assertEquals(10, product.getStock());
    assertEquals(0, product.getReservedStock());
  }

  @Test
  @DisplayName("getAllOrders - should list only the caller's orders when no userId is given and the caller is not admin")
  void getAllOrders_withoutUserIdAsNonAdmin_usesCurrentUser() {
    when(securityUtils.isAdmin()).thenReturn(false);
    when(securityUtils.getCurrentUserId()).thenReturn(5L);
    when(orderRepository.findAll(any(org.springframework.data.jpa.domain.Specification.class),
        any(org.springframework.data.domain.Pageable.class)))
        .thenReturn(org.springframework.data.domain.Page.empty());

    var result = orderService.getAllOrders(null, null, null, null, org.springframework.data.domain.Pageable.unpaged());

    assertTrue(result.isEmpty());
    verify(securityUtils).assertOwnerOrAdmin(5L);
  }

  @Test
  @DisplayName("getOrderById - should hide orders of other users behind a 404")
  void getOrderById_whenNotOwner_throwsNotFound() {
    var order = new OrderEntity(user);
    when(orderRepository.findById(1L)).thenReturn(Optional.of(order));
    doThrow(new org.springframework.security.access.AccessDeniedException("Access denied"))
        .when(securityUtils).assertOwnerOrAdmin(anyLong());

    assertThrows(com.lautarorisso.eCommerce_api.exceptions.ResourceNotFoundException.class,
        () -> orderService.getOrderById(1L));
  }
}
