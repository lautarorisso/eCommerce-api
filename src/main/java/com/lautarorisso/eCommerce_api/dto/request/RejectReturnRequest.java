package com.lautarorisso.eCommerce_api.dto.request;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

@Schema(description = "Why the store turns a return down")
public record RejectReturnRequest(
    @Schema(example = "Pasaron más de 30 días desde la entrega") @NotBlank @Size(max = 300) String reason) {
}
