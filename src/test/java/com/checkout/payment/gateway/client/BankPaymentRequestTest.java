package com.checkout.payment.gateway.client;

import static org.assertj.core.api.Assertions.assertThat;

import com.checkout.payment.gateway.enums.Currency;
import com.checkout.payment.gateway.model.PostPaymentRequest;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

class BankPaymentRequestTest {

  /** The bank expects MM/YYYY: single-digit months get a leading zero, 10-12 are unchanged. */
  @ParameterizedTest(name = "month {0} -> {1}")
  @CsvSource({
      "1,  01/2030",
      "4,  04/2030",
      "9,  09/2030",
      "10, 10/2030",
      "12, 12/2030"
  })
  void expiryIsSentAsTwoDigitMonthAndFourDigitYear(int month, String expected) {
    PostPaymentRequest request =
        new PostPaymentRequest("2222405343248877", month, 2030, Currency.GBP, 1050, "123");

    assertThat(BankPaymentRequest.from(request).expiryDate()).isEqualTo(expected);
  }
}
