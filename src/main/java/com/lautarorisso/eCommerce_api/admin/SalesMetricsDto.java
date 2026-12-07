package com.lautarorisso.eCommerce_api.admin;

import java.math.BigDecimal;
import java.util.List;
import java.util.Map;

import com.lautarorisso.eCommerce_api.enums.OrderStatus;

import io.swagger.v3.oas.annotations.media.Schema;

@Schema(description = "Basic sales metrics")
public record SalesMetricsDto(
    @Schema(description = "Money from orders that were paid (PAID, SHIPPED and DELIVERED)", example = "549.80")
    BigDecimal revenue,
    @Schema(description = "Orders that were paid", example = "4")
    long paidOrders,
    @Schema(description = "All orders", example = "7")
    long totalOrders,
    @Schema(description = "Revenue divided by paid orders", example = "137.45")
    BigDecimal averageOrderValue,
    @Schema(description = "Orders and money per status")
    Map<OrderStatus, StatusMetric> ordersByStatus,
    @Schema(description = "Five best sellers among paid orders")
    List<TopProduct> topProducts,
    @Schema(description = "Units per stock state")
    StockSummary stock,
    @Schema(description = "Products with 5 or fewer units available", example = "2")
    long lowStockProducts) {

  public record StatusMetric(@Schema(example = "3") long orders, @Schema(example = "149.70") BigDecimal amount) {
  }

  public record TopProduct(@Schema(example = "Bluetooth Speaker") String name, @Schema(example = "6") long unitsSold,
      @Schema(example = "354.00") BigDecimal revenue) {
  }

  public record StockSummary(@Schema(example = "1180") long available, @Schema(example = "4") long reserved,
      @Schema(example = "16") long sold) {
  }
}
