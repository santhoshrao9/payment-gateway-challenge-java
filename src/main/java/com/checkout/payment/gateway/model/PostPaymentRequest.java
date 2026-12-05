package com.checkout.payment.gateway.model;

import com.checkout.payment.gateway.validation.ValidExpiry;
import com.fasterxml.jackson.databind.PropertyNamingStrategies;
import com.fasterxml.jackson.databind.annotation.JsonNaming;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Positive;

/**
 * A merchant's request to process a card payment.
 *
 * <p>Boxed types are used so that a missing field is reported as "must not be null" instead of
 * silently defaulting to 0.
 */
@ValidExpiry
@JsonNaming(PropertyNamingStrategies.SnakeCaseStrategy.class)
public record PostPaymentRequest(
    @NotBlank
    @Pattern(regexp = "\\d{14,19}", message = "must be 14-19 numeric characters")
    String cardNumber,

    @NotNull
    @Min(value = 1, message = "must be between 1 and 12")
    @Max(value = 12, message = "must be between 1 and 12")
    Integer expiryMonth,

    @NotNull
    @Min(value = 1000, message = "must be a 4-digit year")
    @Max(value = 9999, message = "must be a 4-digit year")
    Integer expiryYear,

    @NotBlank
    @Pattern(regexp = SupportedCurrencies.REGEX, message = "must be one of " + SupportedCurrencies.LIST)
    String currency,

    @NotNull
    @Positive
    Integer amount,

    @NotBlank
    @Pattern(regexp = "\\d{3,4}", message = "must be 3-4 numeric characters")
    String cvv) {

  public String cardNumberLastFour() {
    return cardNumber.substring(cardNumber.length() - 4);
  }

  /** Never print the full card number or CVV, so the request is safe to log by accident. */
  @Override
  public String toString() {
    return "PostPaymentRequest{cardNumber=****"
        + (cardNumber != null && cardNumber.length() >= 4 ? cardNumberLastFour() : "")
        + ", expiryMonth=" + expiryMonth
        + ", expiryYear=" + expiryYear
        + ", currency=" + currency
        + ", amount=" + amount
        + ", cvv=***}";
  }
}
