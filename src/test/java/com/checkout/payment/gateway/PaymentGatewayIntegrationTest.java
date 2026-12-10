package com.checkout.payment.gateway;

import static org.junit.jupiter.api.Assertions.assertEquals;

import com.checkout.payment.gateway.enums.PaymentStatus;
import com.checkout.payment.gateway.model.PaymentResponse;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.client.TestRestTemplate;
import org.springframework.http.HttpEntity;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.testcontainers.containers.GenericContainer;
import org.testcontainers.containers.wait.strategy.Wait;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.utility.MountableFile;

/**
 * End-to-end tests against the real bank simulator. Testcontainers starts the same Mountebank
 * image and imposter file as docker-compose, on a random free port, so it doesn't clash with a
 * simulator you already have running. Needs Docker running. Run with:
 * <pre>./gradlew integrationTest</pre>
 */
@Tag("integration")
@Testcontainers
// Random management port too, so the test doesn't clash with a gateway already running on 8091.
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT,
    properties = "management.server.port=0")
class PaymentGatewayIntegrationTest {

  private static final int SIMULATOR_PORT = 8080;

  @Container
  static final GenericContainer<?> BANK_SIMULATOR =
      new GenericContainer<>("bbyars/mountebank:2.8.1")
          .withCopyFileToContainer(
              MountableFile.forHostPath("imposters/bank_simulator.ejs"),
              "/imposters/bank_simulator.ejs")
          .withCommand("--configfile", "/imposters/bank_simulator.ejs", "--allowInjection")
          .withExposedPorts(SIMULATOR_PORT)
          // Mountebank logs this once the bank imposter on port 8080 is accepting requests.
          .waitingFor(Wait.forLogMessage(".*Open for business.*", 1));

  /** Point the gateway's bank client at the container instead of localhost:8080. */
  @DynamicPropertySource
  static void bankSimulatorUrl(DynamicPropertyRegistry registry) {
    registry.add("bank.simulator.url", () -> "http://" + BANK_SIMULATOR.getHost() + ":"
        + BANK_SIMULATOR.getMappedPort(SIMULATOR_PORT));
  }

  @Autowired
  private TestRestTemplate rest;

  /** A new payment request with a fresh Idempotency-Key. */
  private static HttpEntity<Map<String, Object>> request(String cardNumber) {
    HttpHeaders headers = new HttpHeaders();
    headers.set("Idempotency-Key", UUID.randomUUID().toString());
    return new HttpEntity<>(Map.of(
        "card_number", cardNumber,
        "expiry_month", 4,
        "expiry_year", 2099,
        "currency", "GBP",
        "amount", 100,
        "cvv", "123"), headers);
  }

  @Test
  void cardEndingInOddDigitIsAuthorizedAndRetrievable() {
    ResponseEntity<PaymentResponse> created =
        rest.postForEntity("/payments", request("2222405343248877"), PaymentResponse.class);

    assertEquals(HttpStatus.CREATED, created.getStatusCode());
    assertEquals(PaymentStatus.AUTHORIZED, created.getBody().status());
    assertEquals("8877", created.getBody().cardNumberLastFour());

    ResponseEntity<PaymentResponse> fetched =
        rest.getForEntity("/payments/" + created.getBody().id(), PaymentResponse.class);
    assertEquals(HttpStatus.OK, fetched.getStatusCode());
    assertEquals(created.getBody(), fetched.getBody());
  }

  @Test
  void cardEndingInEvenDigitIsDeclined() {
    ResponseEntity<PaymentResponse> created =
        rest.postForEntity("/payments", request("2222405343248112"), PaymentResponse.class);

    assertEquals(HttpStatus.CREATED, created.getStatusCode());
    assertEquals(PaymentStatus.DECLINED, created.getBody().status());
  }

  @Test
  void cardEndingInZeroGivesBadGateway() {
    ResponseEntity<String> response =
        rest.postForEntity("/payments", request("2222405343248110"), String.class);

    assertEquals(HttpStatus.BAD_GATEWAY, response.getStatusCode());
  }
}
