package com.checkout.payment.gateway.client;

import com.checkout.payment.gateway.enums.Currency;
import com.checkout.payment.gateway.model.PostPaymentRequest;
import com.fasterxml.jackson.databind.PropertyNamingStrategies;
import com.fasterxml.jackson.databind.annotation.JsonNaming;

/**
 * The bank's request format: expiry as "MM/YYYY" and CVV as a string (keeps leading zeros).
 */
@JsonNaming(PropertyNamingStrategies.SnakeCaseStrategy.class)
public record BankPaymentRequest(
    String cardNumber,
    String expiryDate,
    Currency currency,
    int amount,
    String cvv) {

  public static BankPaymentRequest from(PostPaymentRequest request) {
    return new BankPaymentRequest(
        request.cardNumber(),
        String.format("%02d/%d", request.expiryMonth(), request.expiryYear()),
        request.currency(),
        request.amount(),
        request.cvv());
  }

  @Override
  public String toString() {
    return "BankPaymentRequest{cardNumber=****, expiryDate=" + expiryDate
        + ", currency=" + currency + ", amount=" + amount + ", cvv=***}";
  }
}
