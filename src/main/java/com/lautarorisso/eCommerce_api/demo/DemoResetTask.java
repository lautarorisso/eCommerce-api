package com.lautarorisso.eCommerce_api.demo;

import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import lombok.RequiredArgsConstructor;

/** Every 6 hours (configurable with demo.reset-cron) the sandbox returns to its initial state. */
@Component
@RequiredArgsConstructor
@ConditionalOnProperty(name = "demo.enabled", havingValue = "true")
public class DemoResetTask {

  private final DemoResetService resetService;

  @Scheduled(cron = "${demo.reset-cron:0 0 */6 * * *}")
  public void resetDemoData() {
    resetService.reset();
  }
}
