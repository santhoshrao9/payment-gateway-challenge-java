package com.checkout.payment.gateway.controller;

import com.checkout.payment.gateway.enums.PaymentStatus;
import com.checkout.payment.gateway.model.ErrorResponse;
import com.checkout.payment.gateway.model.PaymentResponse;
import com.checkout.payment.gateway.model.PostPaymentRequest;
import com.checkout.payment.gateway.model.ProcessedPayment;
import com.checkout.payment.gateway.model.RejectedPaymentResponse;
import com.checkout.payment.gateway.service.PaymentGatewayService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.headers.Header;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.media.ExampleObject;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import java.net.URI;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/payments")
@Tag(name = "Payments", description = "Process card payments through the acquiring bank and "
    + "retrieve previous payments. The full card number and CVV are never returned.")
public class PaymentGatewayController {

  public static final String IDEMPOTENCY_KEY_HEADER = "Idempotency-Key";

  private static final String JSON = MediaType.APPLICATION_JSON_VALUE;

  private final PaymentGatewayService paymentGatewayService;

  public PaymentGatewayController(PaymentGatewayService paymentGatewayService) {
    this.paymentGatewayService = paymentGatewayService;
  }

  /**
   * 201 for a new Authorized or Declined payment. 202 for a Pending payment (the bank's answer was
   * lost; it will be reconciled). 200 when the Idempotency-Key replays an earlier payment. Invalid
   * requests, including a missing Idempotency-Key, are rejected with 400.
   *
   * <p>The Idempotency-Key is required so that every merchant retry is safe from double charging.
   */
  @Operation(
      summary = "Process a card payment",
      description = "Validates the request, sends it to the acquiring bank and stores the result. "
          + "Invalid requests are Rejected without calling the bank.")
  @ApiResponse(responseCode = "201",
      description = "The bank authorised or declined the payment. Both are stored and can be "
          + "retrieved with the Location header.",
      headers = @Header(name = "Location", description = "/payments/{id}",
          schema = @Schema(type = "string")),
      content = @Content(mediaType = JSON, schema = @Schema(implementation = PaymentResponse.class),
          examples = {
              @ExampleObject(name = "Authorized", value = ApiExamples.AUTHORIZED),
              @ExampleObject(name = "Declined", value = ApiExamples.DECLINED)}))
  @ApiResponse(responseCode = "200",
      description = "Retry with an Idempotency-Key that was already used: the original payment "
          + "is returned and the bank is not called again.",
      content = @Content(mediaType = JSON, schema = @Schema(implementation = PaymentResponse.class),
          examples = @ExampleObject(name = "Original payment", value = ApiExamples.AUTHORIZED)))
  @ApiResponse(responseCode = "202",
      description = "The bank's answer was lost (timeout, dropped connection or unreadable "
          + "response), so the outcome is unknown. Stored as Pending and reconciled later; "
          + "query it with GET. Retrying with the same Idempotency-Key returns this payment.",
      headers = @Header(name = "Location", description = "/payments/{id}",
          schema = @Schema(type = "string")),
      content = @Content(mediaType = JSON, schema = @Schema(implementation = PaymentResponse.class),
          examples = @ExampleObject(name = "Pending", value = ApiExamples.PENDING)))
  @ApiResponse(responseCode = "400",
      description = "Rejected: the request is invalid, or the Idempotency-Key is missing, blank "
          + "or over 255 characters. All failing fields are listed. The bank is not called and "
          + "nothing is stored.",
      content = @Content(mediaType = JSON,
          schema = @Schema(implementation = RejectedPaymentResponse.class),
          examples = {
              @ExampleObject(name = "Invalid fields", value = ApiExamples.REJECTED_VALIDATION),
              @ExampleObject(name = "Unsupported currency",
                  value = ApiExamples.REJECTED_CURRENCY),
              @ExampleObject(name = "Wrong JSON type", value = ApiExamples.REJECTED_WRONG_TYPE),
              @ExampleObject(name = "Missing Idempotency-Key",
                  value = ApiExamples.REJECTED_MISSING_KEY)}))
  @ApiResponse(responseCode = "409",
      description = "A request with the same Idempotency-Key is still being processed. "
          + "Retry after it finishes.",
      content = @Content(mediaType = JSON, schema = @Schema(implementation = ErrorResponse.class),
          examples = @ExampleObject(name = "In progress", value = ApiExamples.CONFLICT)))
  @ApiResponse(responseCode = "502",
      description = "The bank returned an error or could not be reached. The payment was "
          + "definitely not processed, nothing is stored, and it is safe to retry.",
      content = @Content(mediaType = JSON, schema = @Schema(implementation = ErrorResponse.class),
          examples = @ExampleObject(name = "Bank unavailable",
              value = ApiExamples.BANK_UNAVAILABLE)))
  @PostMapping
  public ResponseEntity<PaymentResponse> processPayment(
      @Valid @RequestBody PostPaymentRequest request,
      @Parameter(description = "Unique per payment (e.g. a UUID or your order id), at most 255 "
          + "characters. Retrying with the same key never charges the card twice.",
          example = "7d3f0c1e-order-1234")
      @RequestHeader(name = IDEMPOTENCY_KEY_HEADER) String idempotencyKey) {
    ProcessedPayment result = paymentGatewayService.processPayment(request, idempotencyKey);
    PaymentResponse payment = result.payment();
    if (result.replayed()) {
      return ResponseEntity.ok(payment);
    }
    HttpStatus status = payment.status() == PaymentStatus.PENDING
        ? HttpStatus.ACCEPTED : HttpStatus.CREATED;
    return ResponseEntity.status(status)
        .location(URI.create("/payments/" + payment.id()))
        .body(payment);
  }

  @Operation(summary = "Retrieve a payment",
      description = "Returns a previously processed payment (Authorized, Declined or Pending). "
          + "Rejected requests were never stored, so they can't be retrieved.")
  @ApiResponse(responseCode = "200", description = "The payment, with the card number masked.",
      content = @Content(mediaType = JSON, schema = @Schema(implementation = PaymentResponse.class),
          examples = @ExampleObject(name = "Authorized", value = ApiExamples.AUTHORIZED)))
  @ApiResponse(responseCode = "404",
      description = "No payment with this id, or the id is not a valid UUID.",
      content = @Content(mediaType = JSON, schema = @Schema(implementation = ErrorResponse.class),
          examples = @ExampleObject(name = "Not found", value = ApiExamples.NOT_FOUND)))
  @GetMapping("/{id}")
  public ResponseEntity<PaymentResponse> getPayment(
      @Parameter(description = "The payment id returned when the payment was processed",
          example = "5bb4dc32-2952-41df-a88b-ab77c1c77d12")
      @PathVariable UUID id) {
    return ResponseEntity.ok(paymentGatewayService.getPaymentById(id));
  }
}
