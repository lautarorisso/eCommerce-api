package com.lautarorisso.eCommerce_api.mapper;

import java.time.Duration;
import java.time.Instant;
import java.time.LocalDateTime;
import java.time.ZoneId;

import org.mapstruct.Mapper;
import org.mapstruct.Mapping;

import com.lautarorisso.eCommerce_api.dto.response.OrderDto;
import com.lautarorisso.eCommerce_api.enums.StockStatus;
import com.lautarorisso.eCommerce_api.model.OrderEntity;

@Mapper(componentModel = "spring", uses = OrderItemMapper.class)
public interface OrderMapper {
  @Mapping(target = "userId", source = "user.id")
  @Mapping(target = "reservationSecondsLeft", expression = "java(secondsLeft(order))")
  OrderDto toDto(OrderEntity order);

  /** Timestamps are stored in the server's zone and published as UTC instants, so browsers show local time. */
  default Instant toInstant(LocalDateTime time) {
    return time == null ? null : time.atZone(ZoneId.systemDefault()).toInstant();
  }

  default Long secondsLeft(OrderEntity order) {
    if (order.getStockStatus() != StockStatus.RESERVED
        || order.getReservationExpiresAt() == null) {
      return null;
    }
    // Both ends as instants: the stored time is in the server zone, so a DST change cannot skew the countdown.
    long seconds = Duration.between(Instant.now(), toInstant(order.getReservationExpiresAt())).getSeconds();
    return Math.max(0, seconds);
  }
}
