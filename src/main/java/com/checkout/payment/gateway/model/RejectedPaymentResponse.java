package com.checkout.payment.gateway.model;

import com.checkout.payment.gateway.enums.PaymentStatus;
import io.swagger.v3.oas.annotations.media.Schema;
import java.util.List;

/**
 * Returned with 400 when the request is invalid. No payment is created and the bank is not called.
 */
public record RejectedPaymentResponse(
    @Schema(description = "Always Rejected", example = "Rejected") PaymentStatus status,
    @Schema(description = "Every failing field as \"<field>: <problem>\", sorted by field")
    List<String> errors) {

  public RejectedPaymentResponse(List<String> errors) {
    this(PaymentStatus.REJECTED, errors);
  }
}
