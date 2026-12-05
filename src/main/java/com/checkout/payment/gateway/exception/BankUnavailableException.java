package com.checkout.payment.gateway.exception;

/**
 * The acquiring bank did not process the payment (error status or unreachable). Safe to retry.
 */
public class BankUnavailableException extends RuntimeException {

  public BankUnavailableException(String message, Throwable cause) {
    super(message, cause);
  }
}
