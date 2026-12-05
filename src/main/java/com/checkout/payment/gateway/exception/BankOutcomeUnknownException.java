package com.checkout.payment.gateway.exception;

/**
 * The request may have reached the acquiring bank, but its answer was lost or unreadable (timeout,
 * dropped connection, unparseable response). The bank may or may not have authorised the payment.
 */
public class BankOutcomeUnknownException extends RuntimeException {

  public BankOutcomeUnknownException(String message, Throwable cause) {
    super(message, cause);
  }
}
