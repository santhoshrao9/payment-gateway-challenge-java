package com.checkout.payment.gateway.validation;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.checkout.payment.gateway.enums.Currency;
import com.checkout.payment.gateway.model.PostPaymentRequest;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.mockito.Mockito;
import jakarta.validation.ConstraintValidatorContext;

class ExpiryValidatorTest {

  // "Now" is 15 March 2026.
  private final ExpiryValidator validator = new ExpiryValidator(
      Clock.fixed(Instant.parse("2026-03-15T10:00:00Z"), ZoneOffset.UTC));

  @ParameterizedTest(name = "{0}/{1} valid={2}")
  @CsvSource({
      "3, 2026, true",    // current month: card valid until the end of the month
      "4, 2026, true",    // next month
      "1, 2027, true",    // next year, earlier month
      "2, 2026, false",   // last month
      "12, 2025, false",  // last year
      "3, 2025, false",   // same month, last year
  })
  void expiryMustNotBeInThePast(int month, int year, boolean expected) {
    assertEquals(expected, validator.isValid(request(month, year), context()));
  }

  /** Years that aren't 4 digits are reported by the field rule ("must be a 4-digit year"). */
  @ParameterizedTest
  @CsvSource({"27", "10000", "2147483647", "-1"})
  void nonFourDigitYearIsLeftToFieldRule(int year) {
    assertTrue(validator.isValid(request(1, year), context()));
  }

  private static PostPaymentRequest request(Integer month, Integer year) {
    return new PostPaymentRequest("2222405343248877", month, year, Currency.GBP, 100, "123");
  }

  private static ConstraintValidatorContext context() {
    return Mockito.mock(ConstraintValidatorContext.class, Mockito.RETURNS_DEEP_STUBS);
  }
}
