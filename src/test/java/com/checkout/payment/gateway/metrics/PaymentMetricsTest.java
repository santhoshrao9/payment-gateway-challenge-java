package com.checkout.payment.gateway.metrics;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.checkout.payment.gateway.client.AcquiringBankClient;
import com.checkout.payment.gateway.client.BankPaymentResponse;
import com.checkout.payment.gateway.exception.BankOutcomeUnknownException;
import com.checkout.payment.gateway.exception.BankUnavailableException;
import io.micrometer.core.instrument.Counter;
import io.micrometer.core.instrument.MeterRegistry;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.mock.mockito.MockBean;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultMatcher;

/**
 * Checks that each POST /payments result is counted under the right outcome. Counters live for the
 * whole Spring context, so each test compares before and after rather than absolute values.
 */
@SpringBootTest
@AutoConfigureMockMvc
class PaymentMetricsTest {

  private static final String REQUEST = """
      {"card_number":"2222405343248877","expiry_month":4,"expiry_year":2099,
       "currency":"GBP","amount":1050,"cvv":"123"}""";

  @Autowired
  private MockMvc mvc;
  @Autowired
  private MeterRegistry registry;
  @MockBean
  private AcquiringBankClient bankClient;

  @Test
  void authorizedPaymentIsCounted() throws Exception {
    when(bankClient.authorize(any())).thenReturn(new BankPaymentResponse(true, "auth-1"));
    double before = processed("authorized");

    pay(UUID.randomUUID().toString(), status().isCreated());

    assertThat(processed("authorized")).isEqualTo(before + 1);
  }

  @Test
  void declinedPaymentIsCounted() throws Exception {
    when(bankClient.authorize(any())).thenReturn(new BankPaymentResponse(false, null));
    double before = processed("declined");

    pay(UUID.randomUUID().toString(), status().isCreated());

    assertThat(processed("declined")).isEqualTo(before + 1);
  }

  @Test
  void pendingPaymentIsCountedAndRaisesThePendingGauge() throws Exception {
    when(bankClient.authorize(any()))
        .thenThrow(new BankOutcomeUnknownException("read timeout", null));
    double before = processed("pending");
    double pendingBefore = pendingGauge();

    pay(UUID.randomUUID().toString(), status().isAccepted());

    assertThat(processed("pending")).isEqualTo(before + 1);
    assertThat(pendingGauge()).isEqualTo(pendingBefore + 1);
  }

  @Test
  void bankUnavailableIsCounted() throws Exception {
    when(bankClient.authorize(any()))
        .thenThrow(new BankUnavailableException("bank returned 503", null));
    double before = processed("bank_unavailable");

    pay(UUID.randomUUID().toString(), status().isBadGateway());

    assertThat(processed("bank_unavailable")).isEqualTo(before + 1);
  }

  @Test
  void idempotentReplayIsCountedSeparatelyFromTheOriginalPayment() throws Exception {
    when(bankClient.authorize(any())).thenReturn(new BankPaymentResponse(true, "auth-1"));
    String key = UUID.randomUUID().toString();
    pay(key, status().isCreated());
    double authorizedBefore = processed("authorized");
    double replayedBefore = processed("replayed");

    pay(key, status().isOk());

    assertThat(processed("replayed")).isEqualTo(replayedBefore + 1);
    assertThat(processed("authorized")).isEqualTo(authorizedBefore);
  }

  @Test
  void rejectedRequestIsNotCountedAsAPayment() throws Exception {
    double before = totalProcessed();

    mvc.perform(post("/payments")
            .header("Idempotency-Key", UUID.randomUUID().toString())
            .contentType(MediaType.APPLICATION_JSON)
            .content("{}"))
        .andExpect(status().isBadRequest());

    // Rejected requests are visible in http.server.requests with status 400 instead.
    assertThat(totalProcessed()).isEqualTo(before);
  }

  private void pay(String idempotencyKey, ResultMatcher expectedStatus) throws Exception {
    mvc.perform(post("/payments")
            .header("Idempotency-Key", idempotencyKey)
            .contentType(MediaType.APPLICATION_JSON)
            .content(REQUEST))
        .andExpect(expectedStatus);
  }

  private double processed(String outcome) {
    Counter counter = registry.find(PaymentMetrics.PROCESSED)
        .tag(PaymentMetrics.OUTCOME_TAG, outcome).counter();
    return counter == null ? 0 : counter.count();
  }

  private double totalProcessed() {
    return registry.find(PaymentMetrics.PROCESSED).counters().stream()
        .mapToDouble(Counter::count).sum();
  }

  private double pendingGauge() {
    return registry.get(PaymentMetrics.PENDING).gauge().value();
  }
}
