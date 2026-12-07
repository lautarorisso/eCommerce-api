package com.lautarorisso.eCommerce_api.admin;

import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.responses.ApiResponses;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;

@RestController
@RequestMapping("/api/admin")
@RequiredArgsConstructor
@Tag(name = "Admin", description = "Back-office: sales metrics")
public class AdminMetricsController {

  private final SalesMetricsService metricsService;

  @GetMapping("/metrics")
  @Operation(summary = "Sales metrics",
      description = "Revenue, orders per status, best sellers and stock per state (available / reserved / sold)")
  @ApiResponses({
      @ApiResponse(responseCode = "200", description = "Metrics calculated"),
      @ApiResponse(responseCode = "403", description = "ADMIN role required")
  })
  public SalesMetricsDto metrics() {
    return metricsService.getMetrics();
  }
}
