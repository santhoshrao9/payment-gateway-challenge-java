package com.checkout.payment.gateway.controller;

import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.hasItem;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.checkout.payment.gateway.client.AcquiringBankClient;
import com.checkout.payment.gateway.client.BankPaymentRequest;
import com.checkout.payment.gateway.client.BankPaymentResponse;
import com.checkout.payment.gateway.enums.Currency;
import com.checkout.payment.gateway.enums.PaymentStatus;
import com.checkout.payment.gateway.exception.BankOutcomeUnknownException;
import com.checkout.payment.gateway.exception.BankUnavailableException;
import com.checkout.payment.gateway.model.PaymentResponse;
import com.checkout.payment.gateway.repository.PaymentsRepository;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;
import java.util.stream.Stream;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.EnumSource;
import org.junit.jupiter.params.provider.MethodSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.ArgumentCaptor;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.mock.mockito.MockBean;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;

@SpringBootTest
@AutoConfigureMockMvc
class PaymentGatewayControllerTest {

  private static final String AUTHORIZED_CARD = "2222405343248877";

  @Autowired
  private MockMvc mvc;
  @Autowired
  private ObjectMapper objectMapper;
  @Autowired
  private PaymentsRepository paymentsRepository;
  @MockBean
  private AcquiringBankClient bankClient;

  private static Map<String, Object> validRequest() {
    Map<String, Object> body = new HashMap<>();
    body.put("card_number", AUTHORIZED_CARD);
    body.put("expiry_month", 4);
    body.put("expiry_year", 2099);
    body.put("currency", "GBP");
    body.put("amount", 1050);
    body.put("cvv", "123");
    return body;
  }

  /** Posts with a fresh Idempotency-Key, i.e. a new (non-retry) payment. */
  private ResultActions postPayment(Object body) throws Exception {
    return postPayment(body, UUID.randomUUID().toString());
  }

  /** Posts with the given Idempotency-Key, or with no header at all when it is null. */
  private ResultActions postPayment(Object body, String idempotencyKey) throws Exception {
    var request = post("/payments")
        .contentType(MediaType.APPLICATION_JSON)
        .content(body instanceof String s ? s : objectMapper.writeValueAsString(body));
    if (idempotencyKey != null) {
      request.header("Idempotency-Key", idempotencyKey);
    }
    return mvc.perform(request);
  }

  private void bankAuthorizes() {
    when(bankClient.authorize(any())).thenReturn(new BankPaymentResponse(true, "auth-code"));
  }

  // --- Processing a payment ---

  @Test
  void authorizedPaymentReturns201WithMaskedCard() throws Exception {
    bankAuthorizes();

    postPayment(validRequest())
        .andExpect(status().isCreated())
        .andExpect(header().string("Location", containsString("/payments/")))
        .andExpect(jsonPath("$.id").isNotEmpty())
        .andExpect(jsonPath("$.status").value("Authorized"))
        .andExpect(jsonPath("$.card_number_last_four").value("8877"))
        .andExpect(jsonPath("$.expiry_month").value(4))
        .andExpect(jsonPath("$.expiry_year").value(2099))
        .andExpect(jsonPath("$.currency").value("GBP"))
        .andExpect(jsonPath("$.amount").value(1050))
        .andExpect(jsonPath("$.card_number").doesNotExist())
        .andExpect(jsonPath("$.cvv").doesNotExist());
  }

  @Test
  void declinedPaymentReturns201WithDeclinedStatus() throws Exception {
    when(bankClient.authorize(any())).thenReturn(new BankPaymentResponse(false, ""));

    postPayment(validRequest())
        .andExpect(status().isCreated())
        .andExpect(jsonPath("$.status").value("Declined"));
  }

  @Test
  void requestIsSentToBankInBankFormat() throws Exception {
    bankAuthorizes();
    Map<String, Object> body = validRequest();
    body.put("cvv", "012");

    postPayment(body).andExpect(status().isCreated());

    ArgumentCaptor<BankPaymentRequest> captor = ArgumentCaptor.forClass(BankPaymentRequest.class);
    verify(bankClient).authorize(captor.capture());
    BankPaymentRequest sent = captor.getValue();
    assertEquals(AUTHORIZED_CARD, sent.cardNumber());
    assertEquals("04/2099", sent.expiryDate());
    assertEquals("012", sent.cvv());
    assertEquals(1050, sent.amount());
  }

  @Test
  void cardNumberLastFourKeepsLeadingZeros() throws Exception {
    bankAuthorizes();
    Map<String, Object> body = validRequest();
    body.put("card_number", "22224053432480123");

    postPayment(body)
        .andExpect(status().isCreated())
        .andExpect(jsonPath("$.card_number_last_four").value("0123"));
  }

  // --- Rejected (invalid) requests ---

  static Stream<Arguments> invalidRequests() {
    return Stream.of(
        Arguments.of("card_number", null, "card_number: must not be blank"),
        Arguments.of("card_number", "2222405343248", "card_number: must be 14-19 numeric characters"),
        Arguments.of("card_number", "22224053432488771234",
            "card_number: must be 14-19 numeric characters"),
        Arguments.of("card_number", "2222-4053-4324-8877",
            "card_number: must be 14-19 numeric characters"),
        Arguments.of("expiry_month", null, "expiry_month: must not be null"),
        Arguments.of("expiry_month", 0, "expiry_month: must be between 1 and 12"),
        Arguments.of("expiry_month", 13, "expiry_month: must be between 1 and 12"),
        Arguments.of("expiry_year", null, "expiry_year: must not be null"),
        Arguments.of("expiry_year", 2020, "expiry_year: card expiry date must be in the future"),
        Arguments.of("currency", null, "currency: must not be null"),
        Arguments.of("currency", "", "currency: must be one of GBP, USD, EUR"),
        Arguments.of("currency", "JPY", "currency: must be one of GBP, USD, EUR"),
        Arguments.of("currency", "gbp", "currency: must be one of GBP, USD, EUR"),
        Arguments.of("currency", "GBPX", "currency: must be one of GBP, USD, EUR"),
        Arguments.of("amount", null, "amount: must not be null"),
        Arguments.of("amount", 0, "amount: must be greater than 0"),
        Arguments.of("amount", -100, "amount: must be greater than 0"),
        Arguments.of("amount", 10.5, "amount: invalid value"),
        Arguments.of("amount", "1050", "amount: invalid value"),
        Arguments.of("amount", true, "amount: invalid value"),
        Arguments.of("expiry_month", "4", "expiry_month: invalid value"),
        Arguments.of("expiry_year", "2099", "expiry_year: invalid value"),
        Arguments.of("card_number", 2222405343248877L, "card_number: invalid value"),
        Arguments.of("cvv", 123, "cvv: invalid value"),
        // Jackson would otherwise map a number to an enum by position: 0 -> GBP.
        Arguments.of("currency", 0, "currency: must be one of GBP, USD, EUR"),
        Arguments.of("currency", 826, "currency: must be one of GBP, USD, EUR"),
        Arguments.of("currency", true, "currency: must be one of GBP, USD, EUR"),
        Arguments.of("cvv", null, "cvv: must not be blank"),
        Arguments.of("cvv", "12", "cvv: must be 3-4 numeric characters"),
        Arguments.of("cvv", "12345", "cvv: must be 3-4 numeric characters"),
        Arguments.of("cvv", "12a", "cvv: must be 3-4 numeric characters"));
  }

  @ParameterizedTest(name = "{0}={1} -> {2}")
  @MethodSource("invalidRequests")
  void invalidRequestIsRejectedWithoutCallingBank(String field, Object value, String error)
      throws Exception {
    Map<String, Object> body = validRequest();
    if (value == null) {
      body.remove(field);
    } else {
      body.put(field, value);
    }

    postPayment(body)
        .andExpect(status().isBadRequest())
        .andExpect(jsonPath("$.status").value("Rejected"))
        .andExpect(jsonPath("$.errors[0]").value(error));

    verify(bankClient, never()).authorize(any());
  }

  @Test
  void allInvalidFieldsAreReportedTogether() throws Exception {
    postPayment(Map.of())
        .andExpect(status().isBadRequest())
        .andExpect(jsonPath("$.status").value("Rejected"))
        .andExpect(jsonPath("$.errors.length()").value(6));
  }

  @Test
  void malformedJsonIsRejected() throws Exception {
    postPayment("{not json")
        .andExpect(status().isBadRequest())
        .andExpect(jsonPath("$.status").value("Rejected"))
        .andExpect(jsonPath("$.errors[0]").value("request body is missing or malformed"));

    verify(bankClient, never()).authorize(any());
  }

  static Stream<Arguments> validBoundaryValues() {
    return Stream.of(
        Arguments.of("card_number", "22224053432481"),          // 14 digits, shortest allowed
        Arguments.of("card_number", "2222405343248877123"),     // 19 digits, longest allowed
        Arguments.of("expiry_month", 1),
        Arguments.of("expiry_month", 12),
        Arguments.of("currency", "GBP"),
        Arguments.of("currency", "USD"),
        Arguments.of("currency", "EUR"),
        Arguments.of("amount", 1),                              // smallest amount: 1 minor unit
        Arguments.of("amount", Integer.MAX_VALUE),
        Arguments.of("cvv", "1234"),                            // 4 digits (e.g. Amex)
        Arguments.of("cvv", "000"));                            // leading zeros are valid
  }

  @ParameterizedTest(name = "{0}={1}")
  @MethodSource("validBoundaryValues")
  void validBoundaryValueIsAccepted(String field, Object value) throws Exception {
    bankAuthorizes();
    Map<String, Object> body = validRequest();
    body.put(field, value);

    postPayment(body).andExpect(status().isCreated());
  }

  @ParameterizedTest(name = "{0}")
  @ValueSource(strings = {"card_number", "cvv"})
  void emptyStringIsRejectedAsBlank(String field) throws Exception {
    Map<String, Object> body = validRequest();
    body.put(field, "");

    postPayment(body)
        .andExpect(status().isBadRequest())
        .andExpect(jsonPath("$.status").value("Rejected"))
        .andExpect(jsonPath("$.errors", hasItem(field + ": must not be blank")));

    verify(bankClient, never()).authorize(any());
  }

  @Test
  void amountTooLargeForIntegerIsRejected() throws Exception {
    Map<String, Object> body = validRequest();
    body.put("amount", 3_000_000_000L);

    postPayment(body)
        .andExpect(status().isBadRequest())
        .andExpect(jsonPath("$.status").value("Rejected"))
        .andExpect(jsonPath("$.errors[0]").value("amount: invalid value"));

    verify(bankClient, never()).authorize(any());
  }

  /** Only the 4-digit error is reported, not also "must be in the future". */
  @ParameterizedTest(name = "expiry_year={0}")
  @ValueSource(ints = {27, 999, 10000})
  void nonFourDigitExpiryYearIsRejectedWithOneClearError(int year) throws Exception {
    Map<String, Object> body = validRequest();
    body.put("expiry_year", year);

    postPayment(body)
        .andExpect(status().isBadRequest())
        .andExpect(jsonPath("$.status").value("Rejected"))
        .andExpect(jsonPath("$.errors.length()").value(1))
        .andExpect(jsonPath("$.errors[0]").value("expiry_year: must be a 4-digit year"));

    verify(bankClient, never()).authorize(any());
  }

  @ParameterizedTest(name = "body: {0}")
  @ValueSource(strings = {"", "[]", "\"payment\""})
  void missingOrNonObjectBodyIsRejected(String body) throws Exception {
    postPayment(body)
        .andExpect(status().isBadRequest())
        .andExpect(jsonPath("$.status").value("Rejected"))
        .andExpect(jsonPath("$.errors[0]").value("request body is missing or malformed"));

    verify(bankClient, never()).authorize(any());
  }

  /**
   * JSON doesn't allow a number with a leading zero ("expiry_month": 01), and a string "01" is the
   * wrong type, so both are rejected. Merchants must send the number 1.
   */
  @ParameterizedTest(name = "expiry_month: {0}")
  @CsvSource(delimiter = '|', value = {
      "01   | request body is missing or malformed",
      "'\"01\"' | expiry_month: invalid value"})
  void zeroPaddedExpiryMonthIsRejected(String month, String error) throws Exception {
    String body = "{\"card_number\":\"2222405343248877\",\"expiry_month\":" + month
        + ",\"expiry_year\":2099,\"currency\":\"GBP\",\"amount\":100,\"cvv\":\"123\"}";

    postPayment(body)
        .andExpect(status().isBadRequest())
        .andExpect(jsonPath("$.status").value("Rejected"))
        .andExpect(jsonPath("$.errors[0]").value(error));

    verify(bankClient, never()).authorize(any());
  }

  @Test
  void nonJsonContentTypeIsUnsupported() throws Exception {
    mvc.perform(post("/payments")
            .header("Idempotency-Key", UUID.randomUUID().toString())
            .contentType(MediaType.TEXT_PLAIN)
            .content("card_number=2222405343248877"))
        .andExpect(status().isUnsupportedMediaType());

    verify(bankClient, never()).authorize(any());
  }

  // --- Bank failures ---

  @Test
  void bankUnavailableReturns502AndStoresNothing() throws Exception {
    when(bankClient.authorize(any()))
        .thenThrow(new BankUnavailableException("Bank returned HTTP 503", null));

    postPayment(validRequest())
        .andExpect(status().isBadGateway())
        .andExpect(jsonPath("$.message").value(containsString("can be retried")));
  }

  @Test
  void unknownBankOutcomeIsStoredAsPendingAndReturns202() throws Exception {
    when(bankClient.authorize(any()))
        .thenThrow(new BankOutcomeUnknownException("Lost the bank's response", null));

    String id = objectMapper.readTree(postPayment(validRequest())
        .andExpect(status().isAccepted())
        .andExpect(header().string("Location", containsString("/payments/")))
        .andExpect(jsonPath("$.status").value("Pending"))
        .andExpect(jsonPath("$.card_number_last_four").value("8877"))
        .andReturn().getResponse().getContentAsString()).get("id").asText();

    mvc.perform(get("/payments/" + id))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.status").value("Pending"));
  }

  @Test
  void retryOfPendingPaymentReturnsSamePaymentWithoutCallingBankAgain() throws Exception {
    when(bankClient.authorize(any()))
        .thenThrow(new BankOutcomeUnknownException("Lost the bank's response", null));
    String key = UUID.randomUUID().toString();

    String id = objectMapper.readTree(postPayment(validRequest(), key)
        .andExpect(status().isAccepted())
        .andReturn().getResponse().getContentAsString()).get("id").asText();

    postPayment(validRequest(), key)
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.id").value(id))
        .andExpect(jsonPath("$.status").value("Pending"));

    verify(bankClient, times(1)).authorize(any());
  }

  // --- Idempotency ---

  @Test
  void missingIdempotencyKeyIsRejectedWithoutCallingBank() throws Exception {
    postPayment(validRequest(), null)
        .andExpect(status().isBadRequest())
        .andExpect(jsonPath("$.status").value("Rejected"))
        .andExpect(jsonPath("$.errors[0]").value("Idempotency-Key: header is required"));

    verify(bankClient, never()).authorize(any());
  }

  @ParameterizedTest(name = "length {0}")
  @ValueSource(ints = {0, 256})
  void blankOrTooLongIdempotencyKeyIsRejectedWithoutCallingBank(int length) throws Exception {
    String key = length == 0 ? "   " : "k".repeat(length);

    postPayment(validRequest(), key)
        .andExpect(status().isBadRequest())
        .andExpect(jsonPath("$.status").value("Rejected"))
        .andExpect(jsonPath("$.errors[0]").value(
            "Idempotency-Key: must be a non-blank value of at most 255 characters"));

    verify(bankClient, never()).authorize(any());
  }

  @Test
  void retryWithSameIdempotencyKeyReturnsOriginalPaymentWithoutCallingBankAgain()
      throws Exception {
    bankAuthorizes();
    String key = UUID.randomUUID().toString();

    String firstId = objectMapper.readTree(postPayment(validRequest(), key)
        .andExpect(status().isCreated())
        .andReturn().getResponse().getContentAsString()).get("id").asText();

    postPayment(validRequest(), key)
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.id").value(firstId))
        .andExpect(jsonPath("$.status").value("Authorized"));

    verify(bankClient, times(1)).authorize(any());
  }

  @Test
  void sameIdempotencyKeyWithDifferentBodyReturnsOriginalPayment() throws Exception {
    bankAuthorizes();
    String key = UUID.randomUUID().toString();
    postPayment(validRequest(), key).andExpect(status().isCreated());

    Map<String, Object> different = validRequest();
    different.put("amount", 9999);
    postPayment(different, key)
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.amount").value(1050));

    verify(bankClient, times(1)).authorize(any());
  }

  @Test
  void idempotencyKeyIsReleasedAfterBankFailureSoRetryReachesBank() throws Exception {
    when(bankClient.authorize(any()))
        .thenThrow(new BankUnavailableException("Bank returned HTTP 503", null))
        .thenReturn(new BankPaymentResponse(true, "auth-code"));
    String key = UUID.randomUUID().toString();

    postPayment(validRequest(), key).andExpect(status().isBadGateway());
    postPayment(validRequest(), key)
        .andExpect(status().isCreated())
        .andExpect(jsonPath("$.status").value("Authorized"));

    verify(bankClient, times(2)).authorize(any());
  }

  @Test
  void differentIdempotencyKeysCreateSeparatePayments() throws Exception {
    bankAuthorizes();

    postPayment(validRequest(), UUID.randomUUID().toString()).andExpect(status().isCreated());
    postPayment(validRequest(), UUID.randomUUID().toString()).andExpect(status().isCreated());

    verify(bankClient, times(2)).authorize(any());
  }

  // --- Retrieving a payment ---

  /**
   * For every status a POST can create, GET returns exactly what POST returned, still masked, and
   * reads it from storage: the bank is only called once, by the POST.
   */
  @ParameterizedTest(name = "{0}")
  @EnumSource(
      value = PaymentStatus.class, names = {"AUTHORIZED", "DECLINED", "PENDING"})
  void retrievedPaymentMatchesProcessedPaymentAndIsMasked(PaymentStatus outcome)
      throws Exception {
    switch (outcome) {
      case AUTHORIZED -> bankAuthorizes();
      case DECLINED -> when(bankClient.authorize(any()))
          .thenReturn(new BankPaymentResponse(false, ""));
      default -> when(bankClient.authorize(any()))
          .thenThrow(new BankOutcomeUnknownException("Lost the bank's response", null));
    }
    String created = postPayment(validRequest())
        .andReturn().getResponse().getContentAsString();
    String id = objectMapper.readTree(created).get("id").asText();

    String retrieved = mvc.perform(get("/payments/" + id))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.status").value(outcome.getName()))
        .andExpect(jsonPath("$.card_number_last_four").value("8877"))
        .andExpect(jsonPath("$.card_number").doesNotExist())
        .andExpect(jsonPath("$.cvv").doesNotExist())
        .andReturn().getResponse().getContentAsString();

    assertEquals(objectMapper.readTree(created), objectMapper.readTree(retrieved));
    verify(bankClient, times(1)).authorize(any());
  }

  @Test
  void storedPaymentIsReturnedWithAllFieldsWithoutCallingBank() throws Exception {
    PaymentResponse payment = new PaymentResponse(UUID.randomUUID(), PaymentStatus.AUTHORIZED,
        "4321", 12, 2030, Currency.USD, 10);
    paymentsRepository.add(payment);

    mvc.perform(get("/payments/" + payment.id()))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.id").value(payment.id().toString()))
        .andExpect(jsonPath("$.status").value("Authorized"))
        .andExpect(jsonPath("$.card_number_last_four").value("4321"))
        .andExpect(jsonPath("$.expiry_month").value(12))
        .andExpect(jsonPath("$.expiry_year").value(2030))
        .andExpect(jsonPath("$.currency").value("USD"))
        .andExpect(jsonPath("$.amount").value(10))
        .andExpect(jsonPath("$.length()").value(7));

    verify(bankClient, never()).authorize(any());
  }

  @Test
  void retrievedCardLastFourKeepsLeadingZeros() throws Exception {
    bankAuthorizes();
    Map<String, Object> body = validRequest();
    body.put("card_number", "22224053432480123");
    String id = objectMapper.readTree(postPayment(body)
        .andReturn().getResponse().getContentAsString()).get("id").asText();

    mvc.perform(get("/payments/" + id))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.card_number_last_four").value("0123"));
  }

  @Test
  void unknownPaymentReturns404() throws Exception {
    mvc.perform(get("/payments/" + UUID.randomUUID()))
        .andExpect(status().isNotFound())
        .andExpect(jsonPath("$.message").value("Payment not found"));
  }

  @Test
  void nonUuidIdReturns404() throws Exception {
    mvc.perform(get("/payments/not-a-uuid"))
        .andExpect(status().isNotFound())
        .andExpect(jsonPath("$.message").value("Payment not found"));
  }

  @Test
  void rejectedRequestCreatesNothingToRetrieve() throws Exception {
    Map<String, Object> body = validRequest();
    body.put("cvv", "1");

    postPayment(body)
        .andExpect(status().isBadRequest())
        .andExpect(jsonPath("$.id").doesNotExist());
  }
}
