package com.checkout.payment.gateway.controller;

import com.checkout.payment.gateway.enums.PaymentStatus;
import com.checkout.payment.gateway.model.PaymentResponse;
import com.checkout.payment.gateway.model.PostPaymentRequest;
import com.checkout.payment.gateway.model.ProcessedPayment;
import com.checkout.payment.gateway.service.PaymentGatewayService;
import jakarta.validation.Valid;
import java.net.URI;
import java.util.UUID;
import org.springframework.http.HttpStatus;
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
public class PaymentGatewayController {

  public static final String IDEMPOTENCY_KEY_HEADER = "Idempotency-Key";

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
  @PostMapping
  public ResponseEntity<PaymentResponse> processPayment(
      @Valid @RequestBody PostPaymentRequest request,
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

  @GetMapping("/{id}")
  public ResponseEntity<PaymentResponse> getPayment(@PathVariable UUID id) {
    return ResponseEntity.ok(paymentGatewayService.getPaymentById(id));
  }
}
