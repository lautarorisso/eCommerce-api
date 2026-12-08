package com.lautarorisso.eCommerce_api.controller;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.tags.Tag;

@RestController
@RequestMapping("/api/config")
@Tag(name = "Config", description = "Public settings the storefront needs")
public class ConfigController {

  private final String walletUrl;

  public ConfigController(@Value("${dmh.wallet-url:http://localhost:4321}") String walletUrl) {
    this.walletUrl = walletUrl;
  }

  @Schema(description = "Public settings")
  public record PublicConfig(
      @Schema(description = "Where the Digital Money House wallet lives, for the 'go to my wallet' link",
          example = "http://localhost:4321")
      String walletUrl) {
  }

  @GetMapping
  @Operation(summary = "Public settings", description = "Nothing secret: only addresses a browser needs")
  public PublicConfig config() {
    return new PublicConfig(walletUrl);
  }
}
