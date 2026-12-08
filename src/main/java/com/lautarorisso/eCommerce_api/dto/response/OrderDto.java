package com.lautarorisso.eCommerce_api.dto.response;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;

import com.lautarorisso.eCommerce_api.enums.OrderStatus;
import com.lautarorisso.eCommerce_api.enums.PaymentMethod;

import io.swagger.v3.oas.annotations.media.Schema;

@Schema(description = "Order information")
public record OrderDto(
    @Schema(description = "Order ID", example = "1")
    Long id,

    @Schema(description = "Items in the order")
    List<OrderItemDto> items,

    @Schema(description = "Total price", example = "59.98")
    BigDecimal totalPrice,

    @Schema(description = "Order status", example = "PENDING")
    OrderStatus status,

    @Schema(description = "Order creation time, in UTC", example = "2026-12-07T18:00:00Z")
    Instant createdAt,

    @Schema(description = "User ID who placed the order", example = "1")
    Long userId,

    @Schema(description = "How the customer pays; decides the reservation window", example = "CARD")
    PaymentMethod paymentMethod,

    @Schema(description = "Until when the stock stays reserved while the order is unpaid, in UTC", example = "2026-12-07T18:15:00Z")
    Instant reservationExpiresAt,

    @Schema(description = "Seconds left before the reservation expires (0 when expired, null when nothing is reserved). "
        + "Independent of time zones", example = "840")
    Long reservationSecondsLeft,

    @Schema(description = "Last payment status reported by the payment provider", example = "approved")
    String paymentStatus) {
}
