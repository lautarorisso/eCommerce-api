package com.lautarorisso.eCommerce_api.dto.request;

import com.lautarorisso.eCommerce_api.enums.ReturnReason;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

@Schema(description = "Why the customer sends a delivered order back")
public record ReturnRequest(
    @Schema(example = "DAMAGED") @NotNull ReturnReason reason,
    @Schema(description = "Optional details", example = "La caja llegó abierta") @Size(max = 500) String comment) {
}
