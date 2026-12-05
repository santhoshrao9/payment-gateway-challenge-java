package com.checkout.payment.gateway.client;

import com.checkout.payment.gateway.exception.BankOutcomeUnknownException;
import com.checkout.payment.gateway.exception.BankUnavailableException;
import java.net.ConnectException;
import java.net.UnknownHostException;
import java.time.Duration;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.web.client.RestTemplateBuilder;
import org.springframework.stereotype.Component;
import org.springframework.web.client.ResourceAccessException;
import org.springframework.web.client.RestClientException;
import org.springframework.web.client.RestClientResponseException;
import org.springframework.web.client.RestTemplate;

@Component
public class BankSimulatorClient implements AcquiringBankClient {

  private static final Logger LOG = LoggerFactory.getLogger(BankSimulatorClient.class);

  private final RestTemplate restTemplate;

  public BankSimulatorClient(
      RestTemplateBuilder builder,
      @Value("${bank.simulator.url}") String bankUrl,
      @Value("${bank.simulator.connect-timeout}") Duration connectTimeout,
      @Value("${bank.simulator.read-timeout}") Duration readTimeout) {
    this.restTemplate = builder
        .rootUri(bankUrl)
        .setConnectTimeout(connectTimeout)
        .setReadTimeout(readTimeout)
        .build();
  }

  @Override
  public BankPaymentResponse authorize(BankPaymentRequest request) {
    BankPaymentResponse response;
    try {
      response = restTemplate.postForObject("/payments", request, BankPaymentResponse.class);
    } catch (RestClientResponseException e) {
      // The bank answered with an error status (e.g. 503), so it did not authorise the payment.
      LOG.warn("Bank returned HTTP {}", e.getStatusCode().value());
      throw new BankUnavailableException("Bank returned HTTP " + e.getStatusCode().value(), e);
    } catch (ResourceAccessException e) {
      // Only a refused connection or an unknown host proves the request never left. Anything else
      // (timeouts, a connection reset mid-response) may have reached the bank, so the outcome is
      // unknown. The JDK uses one exception type for connect and read timeouts, so all timeouts
      // take the safe side.
      if (e.getCause() instanceof ConnectException || e.getCause() instanceof UnknownHostException) {
        LOG.warn("Could not reach bank", e);
        throw new BankUnavailableException("Could not reach bank", e);
      }
      LOG.warn("Lost the bank's response; payment outcome unknown", e);
      throw new BankOutcomeUnknownException("Lost the bank's response", e);
    } catch (RestClientException e) {
      // The bank answered successfully but we could not read the body: it may have authorised.
      LOG.warn("Unreadable response from bank; payment outcome unknown", e);
      throw new BankOutcomeUnknownException("Unreadable response from bank", e);
    }

    if (response == null) {
      throw new BankOutcomeUnknownException("Bank returned an empty response", null);
    }
    return response;
  }
}
