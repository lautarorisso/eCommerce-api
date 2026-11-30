package com.lautarorisso.eCommerce_api.exceptions;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;

class GlobalExceptionHandlerTest {

  private final GlobalExceptionHandler handler = new GlobalExceptionHandler();

  @Test
  @DisplayName("handleIllegalState - should map IllegalStateException to 409 Conflict")
  void handleIllegalState_returns409() {
    var response = handler.handleIllegalState(new IllegalStateException("Order cannot be shipped"));

    assertEquals(HttpStatus.CONFLICT, response.getStatusCode());
    assertNotNull(response.getBody());
    assertEquals(HttpStatus.CONFLICT.value(), response.getBody().status());
  }

  @Test
  @DisplayName("handleGenericException - should keep the status of framework errors (405)")
  void handleGenericException_frameworkError_keepsStatus() {
    var response = handler.handleGenericException(
        new org.springframework.web.HttpRequestMethodNotSupportedException("POST"));

    assertEquals(HttpStatus.METHOD_NOT_ALLOWED, response.getStatusCode());
    assertEquals(405, response.getBody().status());
  }

  @Test
  @DisplayName("handleGenericException - should still return 500 for unexpected errors")
  void handleGenericException_unexpected_returns500() {
    var response = handler.handleGenericException(new RuntimeException("boom"));

    assertEquals(HttpStatus.INTERNAL_SERVER_ERROR, response.getStatusCode());
  }

  @Test
  @DisplayName("handleDataIntegrity - should map unique violations to 409 Conflict")
  void handleDataIntegrity_returns409() {
    var response = handler.handleDataIntegrity(
        new org.springframework.dao.DataIntegrityViolationException("duplicate key"));

    assertEquals(HttpStatus.CONFLICT, response.getStatusCode());
  }
}
