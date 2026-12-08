package com.lautarorisso.eCommerce_api.admin;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.lautarorisso.eCommerce_api.enums.OrderStatus;
import com.lautarorisso.eCommerce_api.repository.OrderItemRepository;
import com.lautarorisso.eCommerce_api.repository.OrderRepository;
import com.lautarorisso.eCommerce_api.repository.ProductRepository;

import lombok.RequiredArgsConstructor;

@Service
@RequiredArgsConstructor
public class SalesMetricsService {

  private static final Set<OrderStatus> PAID_STATUSES = Set.of(OrderStatus.PAID, OrderStatus.SHIPPED,
      OrderStatus.DELIVERED, OrderStatus.RETURN_REQUESTED, OrderStatus.RETURN_APPROVED);
  private static final int LOW_STOCK_THRESHOLD = 5;

  private final OrderRepository orderRepository;
  private final OrderItemRepository orderItemRepository;
  private final ProductRepository productRepository;

  @Transactional(readOnly = true)
  public SalesMetricsDto getMetrics() {
    Map<OrderStatus, SalesMetricsDto.StatusMetric> byStatus = new EnumMap<>(OrderStatus.class);
    for (OrderStatus status : OrderStatus.values()) {
      byStatus.put(status, new SalesMetricsDto.StatusMetric(0, BigDecimal.ZERO));
    }
    long total = 0;
    for (Object[] row : orderRepository.summarizeByStatus()) {
      OrderStatus status = (OrderStatus) row[0];
      long count = ((Number) row[1]).longValue();
      byStatus.put(status, new SalesMetricsDto.StatusMetric(count, new BigDecimal(row[2].toString())));
      total += count;
    }
    // Revenue is money the store kept: a payment refunded while a return is still open no longer counts.
    Object[] collected = orderRepository.summarizeCollected(PAID_STATUSES).get(0);
    long paid = ((Number) collected[0]).longValue();
    BigDecimal revenue = new BigDecimal(collected[1].toString());
    BigDecimal average = paid == 0 ? BigDecimal.ZERO : revenue.divide(BigDecimal.valueOf(paid), 2, RoundingMode.HALF_UP);

    List<SalesMetricsDto.TopProduct> top = orderItemRepository.topSellingProducts(PAID_STATUSES, PageRequest.of(0, 5)).stream()
        .map(r -> new SalesMetricsDto.TopProduct(String.valueOf(r[0]), ((Number) r[1]).longValue(), new BigDecimal(r[2].toString())))
        .toList();

    Object[] stock = productRepository.stockTotals().get(0);
    return new SalesMetricsDto(revenue, paid, total, average, byStatus, top,
        new SalesMetricsDto.StockSummary(((Number) stock[0]).longValue(), ((Number) stock[1]).longValue(), ((Number) stock[2]).longValue()),
        productRepository.countByStockLessThanEqual(LOW_STOCK_THRESHOLD));
  }
}
