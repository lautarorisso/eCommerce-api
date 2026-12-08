package com.lautarorisso.eCommerce_api.dto.request;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

@Schema(description = "Where the customer wants the order delivered")
public record CreateOrderRequest(
    @Schema(description = "Shipping address", example = "Av. Corrientes 1234, CABA, Buenos Aires (C1043)")
    @NotBlank @Size(max = 500) String shippingAddress) {
}
