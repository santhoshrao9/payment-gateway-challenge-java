package com.checkout.payment.gateway.model;

import com.checkout.payment.gateway.enums.Currency;
import com.checkout.payment.gateway.enums.PaymentStatus;
import com.fasterxml.jackson.databind.PropertyNamingStrategies;
import com.fasterxml.jackson.databind.annotation.JsonNaming;
import io.swagger.v3.oas.annotations.media.Schema;
import java.util.UUID;

/**
 * A processed payment, as stored and as returned by both POST and GET /payments.
 *
 * <p>Only the last four digits of the card are kept: the full card number and CVV are never
 * stored. The last four digits are a String so that leading zeros ("0123") are preserved.
 */
@JsonNaming(PropertyNamingStrategies.SnakeCaseStrategy.class)
public record PaymentResponse(
    @Schema(description = "Payment id, used to retrieve it")
    UUID id,
    @Schema(description = "Authorized, Declined, or Pending when the bank's answer was lost. "
        + "Never Rejected: rejected requests are not stored.")
    PaymentStatus status,
    @Schema(description = "Last four digits of the card; the full number is never returned",
        example = "8877")
    String cardNumberLastFour,
    @Schema(example = "4")
    int expiryMonth,
    @Schema(example = "2030")
    int expiryYear,
    @Schema(example = "GBP")
    Currency currency,
    @Schema(description = "Minor units", example = "1050")
    int amount) {
}
