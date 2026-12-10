package com.checkout.payment.gateway.repository;

import com.checkout.payment.gateway.enums.PaymentStatus;
import com.checkout.payment.gateway.model.PaymentResponse;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import org.springframework.stereotype.Repository;

/**
 * In-memory payment store (the challenge allows a test double instead of a database).
 * ConcurrentHashMap because requests are handled on multiple threads.
 */
@Repository
public class PaymentsRepository {

  private final Map<UUID, PaymentResponse> payments = new ConcurrentHashMap<>();

  public void add(PaymentResponse payment) {
    payments.put(payment.id(), payment);
  }

  public Optional<PaymentResponse> get(UUID id) {
    return Optional.ofNullable(payments.get(id));
  }

  /** Scans every payment; fine in memory, a database would use an indexed count. */
  public long countByStatus(PaymentStatus status) {
    return payments.values().stream().filter(payment -> payment.status() == status).count();
  }
}
