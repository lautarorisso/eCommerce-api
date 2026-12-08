package com.lautarorisso.eCommerce_api.demo;

import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;

/** Every 6 hours (configurable with demo.reset-cron) the sandbox returns to its initial state. */
@Slf4j
@Component
@RequiredArgsConstructor
@ConditionalOnProperty(name = "demo.enabled", havingValue = "true")
public class DemoResetTask {

  private final DemoResetService resetService;

  @Scheduled(cron = "${demo.reset-cron:0 0 */6 * * *}")
  public void resetDemoData() {
    try {
      resetService.reset();
    } catch (RuntimeException e) {
      log.error("Demo reset failed; the data stays as it was until the next run", e);
    }
  }
}
