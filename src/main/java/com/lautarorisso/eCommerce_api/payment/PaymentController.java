package com.lautarorisso.eCommerce_api.payment;

import java.util.Map;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.media.ExampleObject;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.responses.ApiResponses;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;

@Slf4j
@RestController
@RequestMapping("/api")
@RequiredArgsConstructor
@Tag(name = "Payments", description = "Mercado Pago sandbox checkout and webhook")
public class PaymentController {

  private final PaymentService paymentService;

  @Value("${mercadopago.webhook-secret:}")
  private String webhookSecret;

  @PostMapping("/orders/{orderId}/payment")
  @Operation(summary = "Start the payment of an order",
      description = "Re-checks the stock reservation and returns the Mercado Pago checkout URL. With a test access token "
          + "use `sandboxCheckoutUrl`. The order becomes PAID (and its stock sold) when Mercado Pago calls the webhook")
  @ApiResponses({
      @ApiResponse(responseCode = "200", description = "Checkout created"),
      @ApiResponse(responseCode = "404", description = "Order not found"),
      @ApiResponse(responseCode = "409", description = "Order is not payable or its reservation expired"),
      @ApiResponse(responseCode = "503", description = "MP_ACCESS_TOKEN is not configured")
  })
  public PaymentService.CheckoutDto startPayment(@PathVariable Long orderId) {
    return paymentService.createCheckout(orderId);
  }

  @PostMapping("/payments/webhook")
  @ResponseStatus(HttpStatus.OK)
  @Operation(summary = "Mercado Pago webhook",
      description = "Called by Mercado Pago, not by clients. The payment is fetched from Mercado Pago and applied "
          + "idempotently: approved -> order PAID and stock sold; rejected -> order cancelled and stock released")
  @ApiResponses({
      @ApiResponse(responseCode = "200", description = "Notification processed (or ignored)"),
      @ApiResponse(responseCode = "401", description = "Invalid signature")
  })
  public Map<String, String> webhook(
      @RequestParam(value = "data.id", required = false) String dataIdParam,
      @RequestParam(value = "type", required = false) String type,
      @RequestHeader(value = "x-signature", required = false) String signature,
      @RequestHeader(value = "x-request-id", required = false) String requestId,
      @io.swagger.v3.oas.annotations.parameters.RequestBody(content = @Content(
          examples = @ExampleObject(
              value = "{\"action\":\"payment.updated\",\"type\":\"payment\",\"data\":{\"id\":\"123456789\"}}")))
      @RequestBody(required = false) Map<String, Object> body) {
    String dataId = dataIdParam;
    if (dataId == null && body != null && body.get("data") instanceof Map<?, ?> data && data.get("id") != null) {
      dataId = String.valueOf(data.get("id"));
    }
    String eventType = type != null ? type : body != null ? String.valueOf(body.get("type")) : null;
    if (webhookSecret != null && !webhookSecret.isBlank()
        && !WebhookSignature.isValid(webhookSecret, signature, requestId, dataIdParam != null ? dataIdParam : dataId)) {
      throw new ResponseStatusException(HttpStatus.UNAUTHORIZED, "Invalid webhook signature");
    }
    if (!"payment".equals(eventType) || dataId == null) {
      return Map.of("result", "IGNORED");
    }
    PaymentService.WebhookResult result = paymentService.processPayment(dataId);
    log.info("Webhook for payment {} -> {}", dataId, result);
    return Map.of("result", result.name());
  }
}
