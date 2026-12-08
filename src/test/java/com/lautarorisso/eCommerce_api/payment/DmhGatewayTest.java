package com.lautarorisso.eCommerce_api.payment;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.content;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.header;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.jsonPath;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.method;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.requestTo;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withStatus;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withSuccess;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.List;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.test.web.client.MockRestServiceServer;
import org.springframework.web.client.RestClient;
import org.springframework.web.server.ResponseStatusException;

import com.lautarorisso.eCommerce_api.enums.PaymentMethod;

class DmhGatewayTest {

  private static final String API = "http://wallet/accounts-service";
  private static final String TOKEN = "http://keycloak/token";

  private MockRestServiceServer server;
  private DmhGateway gateway;

  @BeforeEach
  void setUp() {
    RestClient.Builder builder = RestClient.builder();
    server = MockRestServiceServer.bindTo(builder).build();
    gateway = new DmhGateway(builder, API, TOKEN, "mostrador", "s3cret", "https://shop.example/");
  }

  private void expectToken(String token) {
    server.expect(requestTo(TOKEN))
        .andExpect(method(HttpMethod.POST))
        .andExpect(content().string(org.hamcrest.Matchers.containsString("grant_type=client_credentials")))
        .andExpect(content().string(org.hamcrest.Matchers.containsString("client_secret=s3cret")))
        .andRespond(withSuccess("{\"access_token\":\"" + token + "\",\"expires_in\":300}", MediaType.APPLICATION_JSON));
  }

  @Test
  @DisplayName("creates the payment with the store's token, the order as reference and the way back to the shop")
  void createPreference() {
    expectToken("t1");
    server.expect(requestTo(API + "/payments"))
        .andExpect(method(HttpMethod.POST))
        .andExpect(header("Authorization", "Bearer t1"))
        .andExpect(jsonPath("$.externalReference").value("12"))
        .andExpect(jsonPath("$.description").value("Pedido #12"))
        .andExpect(jsonPath("$.items[0].title").value("Mate"))
        .andExpect(jsonPath("$.items[0].quantity").value(2))
        .andExpect(jsonPath("$.returnUrl").value("https://shop.example/?order=12"))
        .andExpect(jsonPath("$.orderUrl").value("https://shop.example/#pedido/12"))
        .andRespond(withSuccess("{\"id\":\"pay-1\",\"checkoutUrl\":\"http://wallet/pagar/pay-1\"}",
            MediaType.APPLICATION_JSON));

    PaymentGateway.Preference preference = gateway.createPreference(new PaymentGateway.PreferenceRequest(12L,
        List.of(new PaymentGateway.Item("Mate", 2, new BigDecimal("100.00"))), PaymentMethod.CARD,
        LocalDateTime.now().plusMinutes(15)));

    assertEquals("pay-1", preference.id());
    assertEquals("http://wallet/pagar/pay-1", preference.checkoutUrl());
    server.verify();
  }

  @Test
  @DisplayName("reuses the token and maps the wallet's statuses to the words the webhook handler knows")
  void getPayment_reusesTokenAndMapsStatus() {
    expectToken("t1");
    server.expect(requestTo(API + "/payments/pay-1")).andExpect(header("Authorization", "Bearer t1"))
        .andRespond(withSuccess("{\"id\":\"pay-1\",\"status\":\"APPROVED\",\"externalReference\":\"12\",\"amount\":200.00}",
            MediaType.APPLICATION_JSON));
    server.expect(requestTo(API + "/payments/pay-2")).andExpect(header("Authorization", "Bearer t1"))
        .andRespond(withSuccess("{\"id\":\"pay-2\",\"status\":\"EXPIRED\",\"externalReference\":\"13\",\"amount\":50}",
            MediaType.APPLICATION_JSON));

    PaymentGateway.GatewayPayment approved = gateway.getPayment("pay-1");
    PaymentGateway.GatewayPayment expired = gateway.getPayment("pay-2");

    assertEquals("approved", approved.status());
    assertEquals("12", approved.externalReference());
    assertEquals(0, new BigDecimal("200.00").compareTo(approved.amount()));
    assertEquals("cancelled", expired.status());
    server.verify();
  }

  @Test
  @DisplayName("a token the wallet no longer accepts is replaced once")
  void unauthorized_refreshesTokenOnce() {
    expectToken("old");
    server.expect(requestTo(API + "/payments/pay-1/refund")).andExpect(header("Authorization", "Bearer old"))
        .andRespond(withStatus(HttpStatus.UNAUTHORIZED));
    expectToken("new");
    server.expect(requestTo(API + "/payments/pay-1/refund")).andExpect(header("Authorization", "Bearer new"))
        .andRespond(withSuccess("{\"id\":\"pay-1\",\"status\":\"REFUNDED\"}", MediaType.APPLICATION_JSON));

    gateway.refund("pay-1");
    server.verify();
  }

  @Test
  @DisplayName("wallet errors become 502 for the API's clients")
  void walletError_isBadGateway() {
    expectToken("t1");
    server.expect(requestTo(API + "/payments/pay-1/refund"))
        .andRespond(withStatus(HttpStatus.CONFLICT).body("{\"message\":\"The merchant balance does not cover this refund\"}"));

    ResponseStatusException error = assertThrows(ResponseStatusException.class, () -> gateway.refund("pay-1"));
    assertEquals(HttpStatus.BAD_GATEWAY, error.getStatusCode());
  }

  @Test
  @DisplayName("a wallet that is still starting is reported as such")
  void walletStarting() {
    expectToken("t1");
    server.expect(requestTo(API + "/payments/pay-1")).andRespond(withStatus(HttpStatus.SERVICE_UNAVAILABLE));

    ResponseStatusException error = assertThrows(ResponseStatusException.class, () -> gateway.getPayment("pay-1"));
    assertEquals(HttpStatus.BAD_GATEWAY, error.getStatusCode());
    assertEquals("Payment provider is starting, try again in a few seconds", error.getReason());
  }

  @Test
  @DisplayName("without the client secret payments answer 503")
  void notConfigured() {
    DmhGateway unconfigured = new DmhGateway(RestClient.builder(), API, TOKEN, "mostrador", "", "http://shop");
    ResponseStatusException error = assertThrows(ResponseStatusException.class, () -> unconfigured.getPayment("x"));
    assertEquals(HttpStatus.SERVICE_UNAVAILABLE, error.getStatusCode());
  }
}
