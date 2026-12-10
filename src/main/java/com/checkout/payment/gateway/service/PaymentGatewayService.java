package com.checkout.payment.gateway.service;

import com.checkout.payment.gateway.client.AcquiringBankClient;
import com.checkout.payment.gateway.client.BankPaymentRequest;
import com.checkout.payment.gateway.client.BankPaymentResponse;
import com.checkout.payment.gateway.enums.PaymentStatus;
import com.checkout.payment.gateway.exception.BankOutcomeUnknownException;
import com.checkout.payment.gateway.exception.BankUnavailableException;
import com.checkout.payment.gateway.exception.InvalidIdempotencyKeyException;
import com.checkout.payment.gateway.exception.PaymentNotFoundException;
import com.checkout.payment.gateway.metrics.PaymentMetrics;
import com.checkout.payment.gateway.model.PaymentResponse;
import com.checkout.payment.gateway.model.PostPaymentRequest;
import com.checkout.payment.gateway.model.ProcessedPayment;
import com.checkout.payment.gateway.repository.IdempotencyStore;
import com.checkout.payment.gateway.repository.PaymentsRepository;
import java.util.Optional;
import java.util.UUID;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;

@Service
public class PaymentGatewayService {

  private static final Logger LOG = LoggerFactory.getLogger(PaymentGatewayService.class);
  private static final int MAX_IDEMPOTENCY_KEY_LENGTH = 255;

  private final PaymentsRepository paymentsRepository;
  private final IdempotencyStore idempotencyStore;
  private final AcquiringBankClient bankClient;
  private final PaymentMetrics paymentMetrics;

  public PaymentGatewayService(PaymentsRepository paymentsRepository,
      IdempotencyStore idempotencyStore, AcquiringBankClient bankClient,
      PaymentMetrics paymentMetrics) {
    this.paymentsRepository = paymentsRepository;
    this.idempotencyStore = idempotencyStore;
    this.bankClient = bankClient;
    this.paymentMetrics = paymentMetrics;
  }

  public PaymentResponse getPaymentById(UUID id) {
    return paymentsRepository.get(id)
        .orElseThrow(() -> new PaymentNotFoundException("Payment " + id + " not found"));
  }

  /**
   * Sends an already-validated request to the bank and stores the result. A retry with the same
   * idempotency key returns the original payment instead of charging the card again.
   *
   * @throws InvalidIdempotencyKeyException the key is blank or longer than 255 characters
   */
  public ProcessedPayment processPayment(PostPaymentRequest request, String idempotencyKey) {
    if (idempotencyKey == null || idempotencyKey.isBlank()
        || idempotencyKey.length() > MAX_IDEMPOTENCY_KEY_LENGTH) {
      throw new InvalidIdempotencyKeyException(
          "must be a non-blank value of at most " + MAX_IDEMPOTENCY_KEY_LENGTH + " characters");
    }

    Optional<UUID> earlierPayment = idempotencyStore.begin(idempotencyKey);
    if (earlierPayment.isPresent()) {
      LOG.info("Replaying payment {} for repeated Idempotency-Key", earlierPayment.get());
      paymentMetrics.replayed();
      return new ProcessedPayment(getPaymentById(earlierPayment.get()), true);
    }

    try {
      PaymentResponse payment = authorizeAndStore(request);
      // Pending payments keep the key too, so a retry returns the same Pending payment
      // instead of sending a second charge to the bank.
      idempotencyStore.complete(idempotencyKey, payment.id());
      paymentMetrics.paymentProcessed(payment.status());
      return new ProcessedPayment(payment, false);
    } catch (RuntimeException e) {
      if (e instanceof BankUnavailableException) {
        paymentMetrics.bankUnavailable();
      }
      // The bank never saw the request (e.g. connection refused), so a retry is safe.
      idempotencyStore.release(idempotencyKey);
      throw e;
    }
  }

  /**
   * Asks the bank and stores the result. If the bank's answer is lost, the payment is stored as
   * Pending so it has an id the merchant can query, and so it can be reconciled with the bank later.
   *
   * @throws BankUnavailableException the request never reached the bank; nothing is stored
   */
  private PaymentResponse authorizeAndStore(PostPaymentRequest request) {
    // In production this id would also be sent to the bank as our reference for reconciliation.
    UUID paymentId = UUID.randomUUID();

    PaymentStatus status;
    try {
      BankPaymentResponse bankResponse = bankClient.authorize(BankPaymentRequest.from(request));
      status = bankResponse.authorized() ? PaymentStatus.AUTHORIZED : PaymentStatus.DECLINED;
    } catch (BankOutcomeUnknownException e) {
      LOG.warn("Payment {} outcome unknown; stored as Pending for reconciliation", paymentId);
      status = PaymentStatus.PENDING;
    }

    PaymentResponse payment = new PaymentResponse(
        paymentId,
        status,
        request.cardNumberLastFour(),
        request.expiryMonth(),
        request.expiryYear(),
        request.currency(),
        request.amount());
    paymentsRepository.add(payment);

    LOG.info("Payment {} {}", payment.id(), status.getName());
    return payment;
  }
}
