package com.lautarorisso.eCommerce_api.mapper;

import org.mapstruct.Mapper;
import org.mapstruct.Mapping;

import com.lautarorisso.eCommerce_api.dto.response.OrderDto;
import com.lautarorisso.eCommerce_api.model.OrderEntity;

@Mapper(componentModel = "spring", uses = OrderItemMapper.class)
public interface OrderMapper {
  @Mapping(target = "userId", source = "user.id")
  @Mapping(target = "reservationSecondsLeft", expression = "java(secondsLeft(order))")
  OrderDto toDto(OrderEntity order);

  default Long secondsLeft(OrderEntity order) {
    if (order.getStockStatus() != com.lautarorisso.eCommerce_api.enums.StockStatus.RESERVED
        || order.getReservationExpiresAt() == null) {
      return null;
    }
    long seconds = java.time.Duration.between(java.time.LocalDateTime.now(), order.getReservationExpiresAt()).getSeconds();
    return Math.max(0, seconds);
  }
}
