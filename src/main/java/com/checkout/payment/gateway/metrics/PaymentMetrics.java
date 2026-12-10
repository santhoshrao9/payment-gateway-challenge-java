package com.checkout.payment.gateway.metrics;

import com.checkout.payment.gateway.enums.PaymentStatus;
import com.checkout.payment.gateway.repository.PaymentsRepository;
import io.micrometer.core.instrument.Counter;
import io.micrometer.core.instrument.Gauge;
import io.micrometer.core.instrument.MeterRegistry;
import java.util.Locale;
import org.springframework.stereotype.Component;

/**
 * Business metrics that Spring can't measure for us. HTTP status codes and latency (ours and the
 * bank's) come for free from Actuator as {@code http.server.requests} and
 * {@code http.client.requests}.
 *
 * <p>Tags never include payment ids, card digits or idempotency keys: each distinct tag value
 * creates a new time series, and card data must not leave the service.
 */
@Component
public class PaymentMetrics {

  public static final String PROCESSED = "payments.processed";
  public static final String PENDING = "payments.pending";
  public static final String OUTCOME_TAG = "outcome";

  private final MeterRegistry registry;

  public PaymentMetrics(MeterRegistry registry, PaymentsRepository paymentsRepository) {
    this.registry = registry;
    Gauge.builder(PENDING, paymentsRepository,
            repository -> repository.countByStatus(PaymentStatus.PENDING))
        .description("Payments whose bank outcome is unknown, awaiting reconciliation")
        .register(registry);
  }

  /** A payment reached the bank: authorized, declined or pending. */
  public void paymentProcessed(PaymentStatus status) {
    increment(status.name().toLowerCase(Locale.ROOT));
  }

  /** The bank definitely didn't process the payment (502). */
  public void bankUnavailable() {
    increment("bank_unavailable");
  }

  /** A retry with a known Idempotency-Key returned the original payment. */
  public void replayed() {
    increment("replayed");
  }

  private void increment(String outcome) {
    Counter.builder(PROCESSED)
        .description("POST /payments results, by outcome")
        .tag(OUTCOME_TAG, outcome)
        .register(registry)
        .increment();
  }
}
