package com.lautarorisso.eCommerce_api.dto.request;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.Size;

@Schema(description = "Only for orders placed before customers gave their address")
public record ShipOrderRequest(
    @Schema(description = "Used only if the order has no shipping address", example = "Av. Corrientes 1234, CABA")
    @Size(max = 500) String shippingAddress) {
}
