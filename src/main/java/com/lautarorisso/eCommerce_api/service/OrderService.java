package com.lautarorisso.eCommerce_api.service;

import java.math.BigDecimal;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;

import com.lautarorisso.eCommerce_api.dto.response.OrderDto;
import com.lautarorisso.eCommerce_api.enums.OrderStatus;
import com.lautarorisso.eCommerce_api.enums.PaymentMethod;
import com.lautarorisso.eCommerce_api.enums.ReturnReason;

public interface OrderService {
  OrderDto createOrder(Long cartId, PaymentMethod paymentMethod, String shippingAddress);

  Page<OrderDto> getAllOrders(Long userId, OrderStatus status, BigDecimal minTotal, BigDecimal maxTotal,
      Pageable pageable);

  OrderDto getOrderById(Long orderId);

  void cancelOrder(Long orderId);


  /** Ships to the customer's address with a generated tracking number. */
  OrderDto shipOrder(Long orderId, String addressIfMissing);

  void deliverOrder(Long orderId);

  /** Customer: asks to send a delivered order back. */
  OrderDto requestReturn(Long orderId, ReturnReason reason, String comment);

  /** Admin: accepts the return and gives the customer a code to send the package back. */
  OrderDto approveReturn(Long orderId);

  /** Admin: turns the return down. */
  OrderDto rejectReturn(Long orderId, String reason);

}
