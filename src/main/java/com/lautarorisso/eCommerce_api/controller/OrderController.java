package com.lautarorisso.eCommerce_api.controller;

import java.math.BigDecimal;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.web.PageableDefault;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

import com.lautarorisso.eCommerce_api.dto.request.CreateOrderRequest;
import com.lautarorisso.eCommerce_api.dto.request.ReturnRequest;
import com.lautarorisso.eCommerce_api.dto.request.ShipOrderRequest;
import com.lautarorisso.eCommerce_api.dto.response.OrderDto;
import com.lautarorisso.eCommerce_api.enums.OrderStatus;
import com.lautarorisso.eCommerce_api.enums.PaymentMethod;
import com.lautarorisso.eCommerce_api.service.OrderService;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.responses.ApiResponses;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;

@RestController
@RequestMapping("/api/orders")
@RequiredArgsConstructor
@Tag(name = "Orders", description = "Manage orders")
public class OrderController {

  private final OrderService orderService;

  @PostMapping
  @ResponseStatus(HttpStatus.CREATED)
  @Operation(summary = "Create an order", description = "Creates an order from a cart, to the shipping address in the body, reserves the stock and marks the cart as checked out. The reservation lasts 15 minutes for CARD (wallet) and 24 hours for TRANSFER; after that the stock goes back to available")
  @ApiResponses({
      @ApiResponse(responseCode = "201", description = "Order created"),
      @ApiResponse(responseCode = "400", description = "Cart is empty, or the shipping address is missing"),
      @ApiResponse(responseCode = "404", description = "Cart not found")
  })
  public OrderDto createOrder(@RequestParam Long cartId,
      @RequestParam(defaultValue = "CARD") PaymentMethod paymentMethod,
      @Valid @RequestBody CreateOrderRequest request) {
    return orderService.createOrder(cartId, paymentMethod, request.shippingAddress());
  }

  @GetMapping
  @Operation(summary = "List orders", description = "Admins get all orders (optionally filtered by userId); regular users get their own orders")
  @ApiResponses({
      @ApiResponse(responseCode = "200", description = "Orders found"),
      @ApiResponse(responseCode = "403", description = "Access denied")
  })
  public Page<OrderDto> listOrders(
      @RequestParam(required = false) Long userId,
      @RequestParam(required = false) OrderStatus status,
      @RequestParam(required = false) BigDecimal minTotal,
      @RequestParam(required = false) BigDecimal maxTotal,
      @PageableDefault(size = 20) Pageable pageable) {
    return orderService.getAllOrders(userId, status, minTotal, maxTotal, pageable);
  }

  @GetMapping("/user/{userId}")
  @Operation(summary = "Get user orders", description = "Returns a paginated list of orders for a user with optional filters")
  @ApiResponses({
      @ApiResponse(responseCode = "200", description = "Orders found"),
      @ApiResponse(responseCode = "404", description = "User not found")
  })
  public Page<OrderDto> getAllOrders(
      @PathVariable Long userId,
      @RequestParam(required = false) OrderStatus status,
      @RequestParam(required = false) BigDecimal minTotal,
      @RequestParam(required = false) BigDecimal maxTotal,
      @PageableDefault(size = 20) Pageable pageable) {
    return orderService.getAllOrders(userId, status, minTotal, maxTotal, pageable);
  }

  @GetMapping("/{orderId}")
  @Operation(summary = "Get order by ID", description = "Returns a single order")
  @ApiResponses({
      @ApiResponse(responseCode = "200", description = "Order found"),
      @ApiResponse(responseCode = "404", description = "Order not found")
  })
  public OrderDto getOrderById(@PathVariable Long orderId) {
    return orderService.getOrderById(orderId);
  }

  @PatchMapping("/{orderId}/cancel")
  @ResponseStatus(HttpStatus.NO_CONTENT)
  @Operation(summary = "Cancel an order", description = "Cancels an order (only if it is PENDING)")
  @ApiResponses({
      @ApiResponse(responseCode = "204", description = "Order cancelled"),
      @ApiResponse(responseCode = "400", description = "Order cannot be cancelled in its current status"),
      @ApiResponse(responseCode = "404", description = "Order not found")
  })
  public void cancelOrder(@PathVariable Long orderId) {
    orderService.cancelOrder(orderId);
  }

  @PatchMapping("/{orderId}/ship")
  @Operation(summary = "Ship an order (admin)",
      description = "Marks a PAID order as SHIPPED to the address the customer gave, with a generated tracking number. "
          + "No body is needed; orders placed before customers gave their address need `{\"shippingAddress\": ...}`")
  @ApiResponses({
      @ApiResponse(responseCode = "200", description = "Order shipped; the response carries the tracking number"),
      @ApiResponse(responseCode = "404", description = "Order not found"),
      @ApiResponse(responseCode = "409", description = "Order cannot be shipped in its current status")
  })
  public OrderDto shipOrder(@PathVariable Long orderId,
      @Valid @RequestBody(required = false) ShipOrderRequest request) {
    return orderService.shipOrder(orderId, request == null ? null : request.shippingAddress());
  }

  @PatchMapping("/{orderId}/deliver")
  @ResponseStatus(HttpStatus.NO_CONTENT)
  @Operation(summary = "Deliver an order", description = "Marks an order as DELIVERED (only if it is SHIPPED)")
  @ApiResponses({
      @ApiResponse(responseCode = "204", description = "Order delivered"),
      @ApiResponse(responseCode = "400", description = "Order cannot be delivered in its current status"),
      @ApiResponse(responseCode = "404", description = "Order not found")
  })
  public void deliverOrder(@PathVariable Long orderId) {
    orderService.deliverOrder(orderId);
  }

  @PostMapping("/{orderId}/return")
  @Operation(summary = "Ask to return an order",
      description = "The customer asks to send a DELIVERED order back, up to 30 days after delivery and once per order. "
          + "The order becomes RETURN_REQUESTED until the store approves or rejects it")
  @ApiResponses({
      @ApiResponse(responseCode = "200", description = "Return requested"),
      @ApiResponse(responseCode = "404", description = "Order not found"),
      @ApiResponse(responseCode = "409", description = "Not delivered, already requested, or past the 30-day window")
  })
  public OrderDto requestReturn(@PathVariable Long orderId, @Valid @RequestBody ReturnRequest request) {
    return orderService.requestReturn(orderId, request.reason(), request.comment());
  }
}
