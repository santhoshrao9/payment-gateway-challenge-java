package com.checkout.payment.gateway;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.actuate.observability.AutoConfigureObservability;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.SpringBootTest.WebEnvironment;
import org.springframework.boot.test.web.client.TestRestTemplate;
import org.springframework.boot.test.web.server.LocalManagementPort;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;

/**
 * Health and metrics endpoints, served on the management port only. Starts a real server because
 * a separate management port doesn't exist in a MockMvc test.
 */
@SpringBootTest(webEnvironment = WebEnvironment.RANDOM_PORT,
    properties = "management.server.port=0")
// Spring Boot turns metrics export off in tests unless asked; we want the Prometheus endpoint.
@AutoConfigureObservability(tracing = false)
class ActuatorEndpointsTest {

  @Autowired
  private TestRestTemplate rest;
  @LocalManagementPort
  private int managementPort;
  @LocalServerPort
  private int serverPort;

  @Test
  void livenessAndReadinessAreUp() {
    for (String probe : new String[] {"liveness", "readiness"}) {
      ResponseEntity<String> response = management("/actuator/health/" + probe);
      assertThat(response.getStatusCode()).as(probe).isEqualTo(HttpStatus.OK);
      assertThat(response.getBody()).as(probe).contains("\"status\":\"UP\"");
    }
  }

  @Test
  void prometheusExposesPaymentAndHttpMetrics() {
    // Make one API request so http_server_requests has a sample.
    rest.getForEntity("http://localhost:" + serverPort + "/payments/unknown", String.class);

    ResponseEntity<String> response = management("/actuator/prometheus");

    assertThat(response.getStatusCode()).isEqualTo(HttpStatus.OK);
    assertThat(response.getBody())
        .contains("payments_pending")
        .contains("http_server_requests_seconds")
        .contains("application=\"payment-gateway\"");
  }

  @Test
  void actuatorIsNotReachableOnThePublicApiPort() {
    ResponseEntity<String> response =
        rest.getForEntity("http://localhost:" + serverPort + "/actuator/health", String.class);

    assertThat(response.getStatusCode()).isEqualTo(HttpStatus.NOT_FOUND);
  }

  private ResponseEntity<String> management(String path) {
    return rest.getForEntity("http://localhost:" + managementPort + path, String.class);
  }
}
