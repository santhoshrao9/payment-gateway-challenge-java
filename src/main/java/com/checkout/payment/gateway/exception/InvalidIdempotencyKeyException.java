package com.checkout.payment.gateway.exception;

/**
 * The Idempotency-Key header is blank or too long. The request is rejected without calling the bank.
 */
public class InvalidIdempotencyKeyException extends RuntimeException {

  public InvalidIdempotencyKeyException(String message) {
    super(message);
  }
}
