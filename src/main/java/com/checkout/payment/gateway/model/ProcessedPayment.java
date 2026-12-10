package com.checkout.payment.gateway.model;

/**
 * The result of processing a payment request. Used between the service and the controller only;
 * it is not part of the API.
 *
 * @param payment the payment to return to the merchant
 * @param replayed true if an earlier request with the same Idempotency-Key produced this payment
 */
public record ProcessedPayment(PaymentResponse payment, boolean replayed) {
}
