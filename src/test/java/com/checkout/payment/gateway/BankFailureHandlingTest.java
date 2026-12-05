package com.checkout.payment.gateway;

import static org.springframework.test.web.client.match.MockRestRequestMatchers.requestTo;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withStatus;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withSuccess;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.fasterxml.jackson.databind.ObjectMapper;
import java.net.SocketException;
import java.net.SocketTimeoutException;
import java.util.UUID;
import java.util.stream.Stream;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.client.AutoConfigureMockRestServiceServer;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.test.web.client.MockRestServiceServer;
import org.springframework.test.web.client.ResponseCreator;
import org.springframework.test.web.servlet.MockMvc;

/**
 * Runs the whole app with the real bank client (controller, service, client) against a mocked bank
 * HTTP endpoint, to check that each kind of bank failure becomes the right API response.
 */
@SpringBootTest
@AutoConfigureMockMvc
@AutoConfigureMockRestServiceServer
class BankFailureHandlingTest {

  private static final String REQUEST = """
      {"card_number":"2222405343248877","expiry_month":4,"expiry_year":2099,
       "currency":"GBP","amount":1050,"cvv":"123"}""";

  @Autowired
  private MockMvc mvc;
  @Autowired
  private MockRestServiceServer bank;
  @Autowired
  private ObjectMapper objectMapper;

  @BeforeEach
  void resetBank() {
    bank.reset();
  }

  static Stream<Arguments> unknownOutcomes() {
    return Stream.of(
        Arguments.of("unreadable 200 body",
            withSuccess("not json", MediaType.APPLICATION_JSON)),
        Arguments.of("empty 200 body", withSuccess()),
        Arguments.of("read timeout", (ResponseCreator) request -> {
          throw new SocketTimeoutException("Read timed out");
        }),
        Arguments.of("connection reset", (ResponseCreator) request -> {
          throw new SocketException("Connection reset");
        }));
  }

  @ParameterizedTest(name = "{0}")
  @MethodSource("unknownOutcomes")
  void unknownBankOutcomeIsStoredAsPending(String description, ResponseCreator bankResponse)
      throws Exception {
    bank.expect(requestTo("/payments")).andRespond(bankResponse);

    String body = mvc.perform(post("/payments")
            .header("Idempotency-Key", UUID.randomUUID().toString())
            .contentType(MediaType.APPLICATION_JSON)
            .content(REQUEST))
        .andExpect(status().isAccepted())
        .andExpect(jsonPath("$.status").value("Pending"))
        .andReturn().getResponse().getContentAsString();
    String id = objectMapper.readTree(body).get("id").asText();

    mvc.perform(get("/payments/" + id))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.status").value("Pending"));
    bank.verify();
  }

  @Test
  void bankErrorStatusReturns502AndStoresNothing() throws Exception {
    bank.expect(requestTo("/payments")).andRespond(withStatus(HttpStatus.SERVICE_UNAVAILABLE));

    mvc.perform(post("/payments")
            .header("Idempotency-Key", UUID.randomUUID().toString())
            .contentType(MediaType.APPLICATION_JSON)
            .content(REQUEST))
        .andExpect(status().isBadGateway())
        .andExpect(jsonPath("$.id").doesNotExist());
    bank.verify();
  }
}
