package com.lautarorisso.eCommerce_api.payment;

import java.math.BigDecimal;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneId;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Supplier;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.client.SimpleClientHttpRequestFactory;
import org.springframework.stereotype.Component;
import org.springframework.util.LinkedMultiValueMap;
import org.springframework.util.MultiValueMap;
import org.springframework.web.client.HttpClientErrorException;
import org.springframework.web.client.ResourceAccessException;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientResponseException;
import org.springframework.web.server.ResponseStatusException;

import lombok.extern.slf4j.Slf4j;

/**
 * Digital Money House, the wallet. The store is a merchant there: it signs in with its own Keycloak client (client
 * credentials), creates a payment per order and sends the buyer to the wallet to confirm it. The wallet then calls
 * {@code /api/payments/webhook} with the payment id, and {@link PaymentService} reads the payment back from here.
 */
@Slf4j
@Component
public class DmhGateway implements PaymentGateway {

  private static final Duration TOKEN_MARGIN = Duration.ofSeconds(30);

  private final RestClient api;
  private final RestClient keycloak;
  private final String clientId;
  private final String clientSecret;
  private final String baseUrl;

  private String token;
  private Instant tokenExpiresAt = Instant.EPOCH;

  @Autowired
  public DmhGateway(
      @Value("${dmh.api-url:http://localhost:8080/accounts-service}") String apiUrl,
      @Value("${dmh.token-url:http://localhost:8081/realms/digital-money-house/protocol/openid-connect/token}") String tokenUrl,
      @Value("${dmh.client-id:mostrador}") String clientId,
      @Value("${dmh.client-secret:}") String clientSecret,
      @Value("${app.base-url:http://localhost:8080}") String baseUrl) {
    this(RestClient.builder().requestFactory(timeouts()), apiUrl, tokenUrl, clientId, clientSecret, baseUrl);
  }

  DmhGateway(RestClient.Builder builder, String apiUrl, String tokenUrl, String clientId, String clientSecret,
      String baseUrl) {
    this.api = builder.clone().baseUrl(apiUrl).build();
    this.keycloak = builder.clone().baseUrl(tokenUrl).build();
    this.clientId = clientId;
    this.clientSecret = clientSecret;
    this.baseUrl = baseUrl.endsWith("/") ? baseUrl.substring(0, baseUrl.length() - 1) : baseUrl;
  }

  /** Bounded waits: a slow wallet must not keep request threads (or an order's row lock) busy. */
  private static SimpleClientHttpRequestFactory timeouts() {
    SimpleClientHttpRequestFactory requestFactory = new SimpleClientHttpRequestFactory();
    requestFactory.setConnectTimeout(Duration.ofSeconds(5));
    requestFactory.setReadTimeout(Duration.ofSeconds(15));
    return requestFactory;
  }

  @Override
  public Preference createPreference(PreferenceRequest request) {
    List<Map<String, Object>> items = request.items().stream()
        .map(i -> Map.<String, Object>of("title", i.title(), "quantity", i.quantity(), "unitPrice", i.unitPrice()))
        .toList();
    Map<String, Object> body = new LinkedHashMap<>();
    body.put("externalReference", String.valueOf(request.orderId()));
    body.put("description", "Pedido #" + request.orderId());
    body.put("items", items);
    body.put("expiresAt", request.expiresAt().atZone(ZoneId.systemDefault()).toInstant().toString());
    body.put("returnUrl", baseUrl + "/?order=" + request.orderId());
    body.put("orderUrl", baseUrl + "/#pedido/" + request.orderId());
    Map<?, ?> response = call(() -> api.post().uri("/payments")
        .headers(h -> h.setBearerAuth(token()))
        .body(body).retrieve().body(Map.class));
    return new Preference(str(response.get("id")), str(response.get("checkoutUrl")));
  }

  @Override
  public GatewayPayment getPayment(String paymentId) {
    Map<?, ?> response = call(() -> api.get().uri("/payments/{id}", paymentId)
        .headers(h -> h.setBearerAuth(token()))
        .retrieve().body(Map.class));
    Object amount = response.get("amount");
    return new GatewayPayment(str(response.get("id")), status(str(response.get("status"))),
        str(response.get("externalReference")), amount == null ? null : new BigDecimal(String.valueOf(amount)));
  }

  /** The wallet makes refunds idempotent: refunding a refunded payment answers 200 and moves nothing. */
  @Override
  public void refund(String paymentId) {
    call(() -> api.post().uri("/payments/{id}/refund", paymentId)
        .headers(h -> h.setBearerAuth(token()))
        .retrieve().body(Map.class));
  }

  @Override
  public MerchantSales sales() {
    Map<?, ?> response = call(() -> api.get().uri("/merchant/sales")
        .headers(h -> h.setBearerAuth(token()))
        .retrieve().body(Map.class));
    List<Sale> sales = ((List<?>) response.get("payments")).stream()
        .map(Map.class::cast)
        .map(p -> new Sale(str(p.get("id")), status(str(p.get("status"))), str(p.get("externalReference")),
            new BigDecimal(String.valueOf(p.get("amount"))), str(p.get("paidAt")), str(p.get("refundedAt"))))
        .toList();
    return new MerchantSales(str(response.get("alias")), new BigDecimal(String.valueOf(response.get("balance"))), sales);
  }

  /** The wallet's statuses, in the lower-case words {@link PaymentService} already understands. */
  static String status(String walletStatus) {
    if (walletStatus == null) {
      return null;
    }
    return switch (walletStatus) {
      case "APPROVED" -> "approved";
      case "REJECTED" -> "rejected";
      case "EXPIRED" -> "cancelled";
      case "REFUNDED" -> "refunded";
      default -> walletStatus.toLowerCase();
    };
  }

  private synchronized String token() {
    if (token != null && Instant.now().isBefore(tokenExpiresAt)) {
      return token;
    }
    if (clientSecret == null || clientSecret.isBlank()) {
      throw new ResponseStatusException(HttpStatus.SERVICE_UNAVAILABLE,
          "Payments are not configured: set DMH_CLIENT_SECRET (the store's Digital Money House client secret)");
    }
    MultiValueMap<String, String> form = new LinkedMultiValueMap<>();
    form.add("grant_type", "client_credentials");
    form.add("client_id", clientId);
    form.add("client_secret", clientSecret);
    Map<?, ?> response;
    try {
      response = keycloak.post().contentType(MediaType.APPLICATION_FORM_URLENCODED)
          .body(form).retrieve().body(Map.class);
    } catch (RestClientResponseException e) {
      log.error("Digital Money House rejected the store credentials ({})", e.getStatusCode().value());
      throw new ResponseStatusException(HttpStatus.BAD_GATEWAY, "Payment provider error (" + e.getStatusCode().value() + ")");
    } catch (ResourceAccessException e) {
      log.error("Digital Money House sign-in unreachable: {}", e.getMessage());
      throw new ResponseStatusException(HttpStatus.BAD_GATEWAY, "Payment provider unreachable, try again");
    }
    long expiresIn = response.get("expires_in") instanceof Number n ? n.longValue() : 60;
    token = str(response.get("access_token"));
    tokenExpiresAt = Instant.now().plusSeconds(expiresIn).minus(TOKEN_MARGIN);
    return token;
  }

  private synchronized void forgetToken() {
    token = null;
  }

  /** One retry with a fresh token if the wallet says ours is no longer valid. */
  private <T> T call(Supplier<T> action) {
    try {
      try {
        return action.get();
      } catch (HttpClientErrorException.Unauthorized e) {
        forgetToken();
        return action.get();
      }
    } catch (RestClientResponseException e) {
      log.error("Digital Money House error {}: {}", e.getStatusCode().value(), e.getResponseBodyAsString());
      if (e.getStatusCode().value() == 404) {
        throw new ResponseStatusException(HttpStatus.BAD_GATEWAY, "Payment not found in the wallet");
      }
      if (e.getStatusCode().value() == 503) {
        throw new ResponseStatusException(HttpStatus.BAD_GATEWAY, "Payment provider is starting, try again in a few seconds");
      }
      throw new ResponseStatusException(HttpStatus.BAD_GATEWAY, "Payment provider error (" + e.getStatusCode().value() + ")");
    } catch (ResourceAccessException e) {
      log.error("Digital Money House unreachable: {}", e.getMessage());
      throw new ResponseStatusException(HttpStatus.BAD_GATEWAY, "Payment provider unreachable, try again");
    }
  }

  private static String str(Object value) {
    return value == null ? null : String.valueOf(value);
  }
}
