package com.lautarorisso.eCommerce_api.controller;

import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import com.lautarorisso.eCommerce_api.dto.request.RejectReturnRequest;
import com.lautarorisso.eCommerce_api.dto.response.OrderDto;
import com.lautarorisso.eCommerce_api.payment.PaymentService;
import com.lautarorisso.eCommerce_api.service.OrderService;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.responses.ApiResponses;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;

/** The store's side of a return: approve or reject the request, then receive the package and refund. */
@RestController
@RequestMapping("/api/admin/orders/{orderId}/return")
@RequiredArgsConstructor
@Tag(name = "Returns", description = "Admin: answer return requests and receive returned packages")
public class ReturnController {

  private final OrderService orderService;
  private final PaymentService paymentService;

  @PatchMapping("/approve")
  @Operation(summary = "Approve a return",
      description = "RETURN_REQUESTED -> RETURN_APPROVED, with a generated code the customer ships the package back with")
  @ApiResponses({
      @ApiResponse(responseCode = "200", description = "Approved"),
      @ApiResponse(responseCode = "404", description = "Order not found"),
      @ApiResponse(responseCode = "409", description = "No pending return request")
  })
  public OrderDto approve(@PathVariable Long orderId) {
    return orderService.approveReturn(orderId);
  }

  @PatchMapping("/reject")
  @Operation(summary = "Reject a return", description = "RETURN_REQUESTED -> DELIVERED, with the reason shown to the customer")
  @ApiResponses({
      @ApiResponse(responseCode = "200", description = "Rejected"),
      @ApiResponse(responseCode = "404", description = "Order not found"),
      @ApiResponse(responseCode = "409", description = "No pending return request")
  })
  public OrderDto reject(@PathVariable Long orderId, @Valid @RequestBody RejectReturnRequest request) {
    return orderService.rejectReturn(orderId, request.reason());
  }

  @PatchMapping("/receive")
  @Operation(summary = "Receive the returned package",
      description = "RETURN_APPROVED -> RETURNED: the whole payment goes back to the buyer's wallet and the units back "
          + "to available stock. If the wallet refuses the refund, nothing changes")
  @ApiResponses({
      @ApiResponse(responseCode = "200", description = "Received and refunded"),
      @ApiResponse(responseCode = "404", description = "Order not found"),
      @ApiResponse(responseCode = "409", description = "The return is not approved"),
      @ApiResponse(responseCode = "502", description = "The wallet refused the refund")
  })
  public OrderDto receive(@PathVariable Long orderId) {
    paymentService.completeReturn(orderId);
    return orderService.getOrderById(orderId);
  }
}
