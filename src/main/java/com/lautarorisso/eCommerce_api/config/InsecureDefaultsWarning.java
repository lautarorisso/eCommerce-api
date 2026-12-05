package com.lautarorisso.eCommerce_api.config;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.CommandLineRunner;
import org.springframework.stereotype.Component;

import lombok.extern.slf4j.Slf4j;

@Slf4j
@Component
public class InsecureDefaultsWarning implements CommandLineRunner {

  private static final String DEFAULT_JWT_SECRET = "my-secret-key-for-jwt-token-signing-32-chars";
  private static final String DEFAULT_ADMIN_PASSWORD = "admin123";
  private static final String DEFAULT_DB_PASSWORD = "secret";

  @Value("${jwt.secret}")
  private String jwtSecret;
  @Value("${admin.password}")
  private String adminPassword;
  @Value("${spring.datasource.password:}")
  private String dbPassword;

  @Override
  public void run(String... args) {
    if (DEFAULT_JWT_SECRET.equals(jwtSecret)) {
      log.warn("JWT_SECRET is using the public default value: anyone can forge tokens. Change it before deploying.");
    }
    if (DEFAULT_ADMIN_PASSWORD.equals(adminPassword)) {
      log.warn("ADMIN_PASSWORD is using the public default value. Change it before deploying.");
    }
    if (DEFAULT_DB_PASSWORD.equals(dbPassword)) {
      log.warn("DB_PASSWORD is using the public default value. Change it before deploying.");
    }
  }
}
