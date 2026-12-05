package com.lautarorisso.eCommerce_api.dto.request;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

@Schema(description = "Shipping details required to ship a paid order")
public record ShipOrderRequest(
    @Schema(description = "Shipping address", example = "Calle Falsa 123, Buenos Aires")
    @NotBlank @Size(max = 500) String shippingAddress,
    @Schema(description = "Tracking number", example = "TRACK-001")
    @NotBlank @Size(max = 100) String trackingNumber) {
}
