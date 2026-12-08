package com.lautarorisso.eCommerce_api.payment;

import java.math.BigDecimal;
import java.time.Duration;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.function.Supplier;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.http.client.SimpleClientHttpRequestFactory;
import org.springframework.stereotype.Component;
import org.springframework.web.client.ResourceAccessException;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientResponseException;
import org.springframework.web.server.ResponseStatusException;

import com.lautarorisso.eCommerce_api.enums.PaymentMethod;

import lombok.extern.slf4j.Slf4j;

/** Mercado Pago over HTTP. With a TEST- access token every payment happens in the sandbox. */
@Slf4j
@Component
public class MercadoPagoGateway implements PaymentGateway {

  private static final DateTimeFormatter MP_DATE = DateTimeFormatter.ofPattern("yyyy-MM-dd'T'HH:mm:ss.SSSxxx");

  private final RestClient client;
  private final String accessToken;
  private final String currency;
  private final String baseUrl;

  public MercadoPagoGateway(
      @Value("${mercadopago.access-token:}") String accessToken,
      @Value("${mercadopago.currency:ARS}") String currency,
      @Value("${app.base-url:http://localhost:8080}") String baseUrl,
      @Value("${mercadopago.api-url:https://api.mercadopago.com}") String apiUrl) {
    this.accessToken = accessToken;
    this.currency = currency;
    this.baseUrl = baseUrl.endsWith("/") ? baseUrl.substring(0, baseUrl.length() - 1) : baseUrl;
    // Bounded waits: a slow provider must not keep request threads (or an order's row lock) busy.
    SimpleClientHttpRequestFactory requestFactory = new SimpleClientHttpRequestFactory();
    requestFactory.setConnectTimeout(Duration.ofSeconds(5));
    requestFactory.setReadTimeout(Duration.ofSeconds(15));
    this.client = RestClient.builder().baseUrl(apiUrl).requestFactory(requestFactory).build();
  }

  @Override
  public Preference createPreference(PreferenceRequest request) {
    List<Map<String, Object>> items = new ArrayList<>();
    for (Item item : request.items()) {
      Map<String, Object> m = new LinkedHashMap<>();
      m.put("title", item.title());
      m.put("quantity", item.quantity());
      m.put("unit_price", item.unitPrice());
      m.put("currency_id", currency);
      items.add(m);
    }
    Map<String, Object> body = new LinkedHashMap<>();
    body.put("items", items);
    body.put("external_reference", String.valueOf(request.orderId()));
    body.put("notification_url", baseUrl + "/api/payments/webhook");
    body.put("back_urls", Map.of("success", baseUrl + "/?payment=success",
        "failure", baseUrl + "/?payment=failure", "pending", baseUrl + "/?payment=pending"));
    if (baseUrl.startsWith("https://")) {
      body.put("auto_return", "approved");
    }
    body.put("expires", true);
    body.put("expiration_date_to", request.expiresAt().atZone(ZoneId.systemDefault()).format(MP_DATE));
    List<Map<String, String>> excluded = request.paymentMethod() == PaymentMethod.TRANSFER
        ? List.of(Map.of("id", "credit_card"), Map.of("id", "debit_card"), Map.of("id", "ticket"), Map.of("id", "atm"))
        : List.of(Map.of("id", "bank_transfer"), Map.of("id", "ticket"), Map.of("id", "atm"));
    body.put("payment_methods", Map.of("excluded_payment_types", excluded));

    Map<?, ?> response = call(() -> client.post().uri("/checkout/preferences")
        .header("Authorization", "Bearer " + requireToken())
        .body(body).retrieve().body(Map.class));
    return new Preference(str(response.get("id")), str(response.get("init_point")), str(response.get("sandbox_init_point")));
  }

  @Override
  public GatewayPayment getPayment(String paymentId) {
    Map<?, ?> response = call(() -> client.get().uri("/v1/payments/{id}", paymentId)
        .header("Authorization", "Bearer " + requireToken())
        .retrieve().body(Map.class));
    Object amount = response.get("transaction_amount");
    return new GatewayPayment(str(response.get("id")), str(response.get("status")),
        str(response.get("external_reference")), amount == null ? null : new BigDecimal(String.valueOf(amount)));
  }

  @Override
  public void refund(String paymentId) {
    call(() -> client.post().uri("/v1/payments/{id}/refunds", paymentId)
        .header("Authorization", "Bearer " + requireToken())
        .header("X-Idempotency-Key", UUID.nameUUIDFromBytes(("refund-" + paymentId).getBytes()).toString())
        .body(Map.of()).retrieve().body(Map.class));
  }

  private String requireToken() {
    if (accessToken == null || accessToken.isBlank()) {
      throw new ResponseStatusException(HttpStatus.SERVICE_UNAVAILABLE,
          "Payments are not configured: set MP_ACCESS_TOKEN (Mercado Pago test access token)");
    }
    return accessToken;
  }

  private <T> T call(Supplier<T> action) {
    try {
      T result = action.get();
      return result;
    } catch (RestClientResponseException e) {
      log.error("Mercado Pago error {}: {}", e.getStatusCode().value(), e.getResponseBodyAsString());
      throw new ResponseStatusException(HttpStatus.BAD_GATEWAY, "Payment provider error (" + e.getStatusCode().value() + ")");
    } catch (ResourceAccessException e) {
      log.error("Mercado Pago unreachable: {}", e.getMessage());
      throw new ResponseStatusException(HttpStatus.BAD_GATEWAY, "Payment provider unreachable, try again");
    }
  }

  private static String str(Object value) {
    return value == null ? null : String.valueOf(value);
  }
}
