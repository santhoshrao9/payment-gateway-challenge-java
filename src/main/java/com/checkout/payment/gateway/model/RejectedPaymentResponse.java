package com.checkout.payment.gateway.model;

import com.checkout.payment.gateway.enums.PaymentStatus;
import java.util.List;

/**
 * Returned with 400 when the request is invalid. No payment is created and the bank is not called.
 */
public record RejectedPaymentResponse(PaymentStatus status, List<String> errors) {

  public RejectedPaymentResponse(List<String> errors) {
    this(PaymentStatus.REJECTED, errors);
  }
}
