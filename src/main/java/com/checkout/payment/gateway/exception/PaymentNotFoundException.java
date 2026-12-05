package com.checkout.payment.gateway.exception;

/**
 * No payment exists with the requested id.
 */
public class PaymentNotFoundException extends RuntimeException {

  public PaymentNotFoundException(String message) {
    super(message);
  }
}
