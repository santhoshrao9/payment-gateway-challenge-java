package com.checkout.payment.gateway.repository;

import com.checkout.payment.gateway.exception.IdempotencyConflictException;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import org.springframework.stereotype.Repository;

/**
 * Remembers which payment each Idempotency-Key produced, so a merchant retry returns the original
 * payment instead of charging the card again.
 */
@Repository
public class IdempotencyStore {

  /** Placeholder while the first request for a key is still being processed. */
  private static final UUID IN_PROGRESS = new UUID(0, 0);

  private final Map<String, UUID> paymentIdsByKey = new ConcurrentHashMap<>();

  /**
   * Claims the key for a new request, or finds the payment an earlier request produced.
   *
   * @return the earlier payment's id, or empty if the caller now owns the key and must process
   *     the payment and then call {@link #complete} or {@link #release}
   * @throws IdempotencyConflictException the first request with this key is still in progress
   */
  public Optional<UUID> begin(String key) {
    // putIfAbsent is atomic, so only one of two concurrent requests can claim the key.
    UUID existing = paymentIdsByKey.putIfAbsent(key, IN_PROGRESS);
    if (existing == null) {
      return Optional.empty();
    }
    if (IN_PROGRESS.equals(existing)) {
      throw new IdempotencyConflictException(
          "A request with this Idempotency-Key is still being processed");
    }
    return Optional.of(existing);
  }

  public void complete(String key, UUID paymentId) {
    paymentIdsByKey.put(key, paymentId);
  }

  /** Frees the key after a failure so the merchant can retry with it. */
  public void release(String key) {
    paymentIdsByKey.remove(key);
  }
}
