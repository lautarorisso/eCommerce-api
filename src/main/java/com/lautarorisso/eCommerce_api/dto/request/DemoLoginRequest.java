package com.lautarorisso.eCommerce_api.dto.request;

import com.lautarorisso.eCommerce_api.demo.DemoRole;

import io.swagger.v3.oas.annotations.media.Schema;

@Schema(description = "Sandbox login. The body is optional: without it you get the demo customer.")
public record DemoLoginRequest(
    @Schema(description = "Demo account to log in as", example = "CUSTOMER", defaultValue = "CUSTOMER")
    DemoRole role) {
}
