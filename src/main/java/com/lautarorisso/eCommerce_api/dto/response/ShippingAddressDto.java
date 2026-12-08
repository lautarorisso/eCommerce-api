package com.lautarorisso.eCommerce_api.dto.response;

import io.swagger.v3.oas.annotations.media.Schema;

@Schema(description = "The caller's default shipping address")
public record ShippingAddressDto(
    @Schema(description = "Null until the customer sets one", example = "Av. Corrientes 1234, CABA, Buenos Aires (C1043)")
    String shippingAddress) {
}
