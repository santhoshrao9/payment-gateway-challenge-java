package com.checkout.payment.gateway.repository;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.checkout.payment.gateway.exception.IdempotencyConflictException;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import org.junit.jupiter.api.Test;

class IdempotencyStoreTest {

  private final IdempotencyStore store = new IdempotencyStore();

  @Test
  void firstRequestClaimsKey() {
    assertTrue(store.begin("key").isEmpty());
  }

  @Test
  void completedKeyReturnsOriginalPayment() {
    UUID paymentId = UUID.randomUUID();
    store.begin("key");
    store.complete("key", paymentId);

    assertEquals(Optional.of(paymentId), store.begin("key"));
  }

  @Test
  void keyInProgressIsConflict() {
    store.begin("key");

    assertThrows(IdempotencyConflictException.class, () -> store.begin("key"));
  }

  @Test
  void releasedKeyCanBeClaimedAgain() {
    store.begin("key");
    store.release("key");

    assertTrue(store.begin("key").isEmpty());
  }

  @Test
  void onlyOneOfManyConcurrentRequestsClaimsKey() throws Exception {
    int threads = 20;
    ExecutorService executor = Executors.newFixedThreadPool(threads);
    CountDownLatch start = new CountDownLatch(1);
    List<Future<Boolean>> results = new ArrayList<>();
    for (int i = 0; i < threads; i++) {
      results.add(executor.submit(() -> {
        start.await();
        try {
          return store.begin("key").isEmpty();
        } catch (IdempotencyConflictException e) {
          return false;
        }
      }));
    }
    start.countDown();

    int claimed = 0;
    for (Future<Boolean> result : results) {
      if (result.get()) {
        claimed++;
      }
    }
    executor.shutdown();
    assertEquals(1, claimed);
  }
}
