package com.checkout.payment.gateway.client;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.content;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.method;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.requestTo;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withStatus;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withSuccess;

import com.checkout.payment.gateway.enums.Currency;
import com.checkout.payment.gateway.exception.BankOutcomeUnknownException;
import com.checkout.payment.gateway.exception.BankUnavailableException;
import java.net.ConnectException;
import java.net.SocketException;
import java.net.SocketTimeoutException;
import java.net.UnknownHostException;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.client.RestClientTest;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.test.web.client.MockRestServiceServer;

@RestClientTest(BankSimulatorClient.class)
class BankSimulatorClientTest {

  // MockRestServiceServer sees the path before RestTemplate's root URI is applied.
  private static final String BANK_URL = "/payments";
  private static final BankPaymentRequest REQUEST =
      new BankPaymentRequest("2222405343248877", "04/2099", Currency.GBP, 100, "012");

  @Autowired
  private BankSimulatorClient client;
  @Autowired
  private MockRestServiceServer server;

  @Test
  void sendsRequestInBankFormatAndParsesAuthorizedResponse() {
    server.expect(requestTo(BANK_URL))
        .andExpect(method(HttpMethod.POST))
        .andExpect(content().json("""
            {"card_number":"2222405343248877","expiry_date":"04/2099",
             "currency":"GBP","amount":100,"cvv":"012"}""", true))
        .andRespond(withSuccess("""
            {"authorized":true,"authorization_code":"0bb07405-6d44-4b50-a14f-7ae0beff13ad"}""",
            MediaType.APPLICATION_JSON));

    BankPaymentResponse response = client.authorize(REQUEST);

    assertTrue(response.authorized());
    assertEquals("0bb07405-6d44-4b50-a14f-7ae0beff13ad", response.authorizationCode());
    server.verify();
  }

  @Test
  void parsesDeclinedResponse() {
    server.expect(requestTo(BANK_URL))
        .andRespond(withSuccess("""
            {"authorized":false,"authorization_code":""}""", MediaType.APPLICATION_JSON));

    assertFalse(client.authorize(REQUEST).authorized());
  }

  @Test
  void serviceUnavailableIsBankUnavailable() {
    server.expect(requestTo(BANK_URL)).andRespond(withStatus(HttpStatus.SERVICE_UNAVAILABLE));

    assertThrows(BankUnavailableException.class, () -> client.authorize(REQUEST));
  }

  @Test
  void badRequestIsBankUnavailable() {
    server.expect(requestTo(BANK_URL)).andRespond(withStatus(HttpStatus.BAD_REQUEST)
        .contentType(MediaType.APPLICATION_JSON)
        .body("{\"error_message\":\"Not all required properties were sent in the request\"}"));

    assertThrows(BankUnavailableException.class, () -> client.authorize(REQUEST));
  }

  @Test
  void connectionRefusedIsBankUnavailable() {
    server.expect(requestTo(BANK_URL)).andRespond(request -> {
      throw new ConnectException("Connection refused");
    });

    assertThrows(BankUnavailableException.class, () -> client.authorize(REQUEST));
  }

  @Test
  void unknownHostIsBankUnavailable() {
    server.expect(requestTo(BANK_URL)).andRespond(request -> {
      throw new UnknownHostException("bank.invalid");
    });

    assertThrows(BankUnavailableException.class, () -> client.authorize(REQUEST));
  }

  /** Connect and read timeouts both count as "outcome unknown", whatever the message says. */
  @ParameterizedTest
  @ValueSource(strings = {"Read timed out", "Connect timed out", ""})
  void anyTimeoutIsOutcomeUnknown(String message) {
    server.expect(requestTo(BANK_URL)).andRespond(request -> {
      throw new SocketTimeoutException(message);
    });

    assertThrows(BankOutcomeUnknownException.class, () -> client.authorize(REQUEST));
  }

  @Test
  void connectionResetAfterSendingIsOutcomeUnknown() {
    server.expect(requestTo(BANK_URL)).andRespond(request -> {
      throw new SocketException("Connection reset");
    });

    assertThrows(BankOutcomeUnknownException.class, () -> client.authorize(REQUEST));
  }

  @Test
  void emptySuccessBodyIsOutcomeUnknown() {
    server.expect(requestTo(BANK_URL)).andRespond(withSuccess());

    assertThrows(BankOutcomeUnknownException.class, () -> client.authorize(REQUEST));
  }

  @Test
  void unreadableSuccessBodyIsOutcomeUnknown() {
    server.expect(requestTo(BANK_URL))
        .andRespond(withSuccess("not json", MediaType.APPLICATION_JSON));

    assertThrows(BankOutcomeUnknownException.class, () -> client.authorize(REQUEST));
  }
}
