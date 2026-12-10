package com.checkout.payment.gateway.model;

import com.checkout.payment.gateway.enums.Currency;
import com.checkout.payment.gateway.validation.ValidExpiry;
import com.fasterxml.jackson.databind.PropertyNamingStrategies;
import com.fasterxml.jackson.databind.annotation.JsonNaming;
import io.swagger.v3.oas.annotations.media.Schema;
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
    @Schema(description = "Full card number, digits only", example = "2222405343248877")
    @NotBlank
    @Pattern(regexp = "\\d{14,19}", message = "must be 14-19 numeric characters")
    String cardNumber,

    @Schema(description = "1-12", example = "4")
    @NotNull
    @Min(value = 1, message = "must be between 1 and 12")
    @Max(value = 12, message = "must be between 1 and 12")
    Integer expiryMonth,

    @Schema(description = "4-digit year. Month and year must not be in the past.", example = "2030")
    @NotNull
    @Min(value = 1000, message = "must be a 4-digit year")
    @Max(value = 9999, message = "must be a 4-digit year")
    Integer expiryYear,

    @Schema(description = "ISO 4217 code, uppercase", example = "GBP")
    @NotNull
    Currency currency,

    @Schema(description = "Integer in minor units: 1050 is GBP 10.50. Must be at least 1; "
        + "zero-amount card verification is not supported.", minimum = "1",
        example = "1050")
    @NotNull
    @Positive
    Integer amount,

    @Schema(description = "3-4 digits, as a string so leading zeros are kept", example = "123")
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
