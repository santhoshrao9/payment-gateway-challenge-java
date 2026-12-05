package com.checkout.payment.gateway.validation;

import com.checkout.payment.gateway.model.PostPaymentRequest;
import jakarta.validation.ConstraintValidator;
import jakarta.validation.ConstraintValidatorContext;
import java.time.Clock;
import java.time.YearMonth;

public class ExpiryValidator implements ConstraintValidator<ValidExpiry, PostPaymentRequest> {

  private final Clock clock;

  // Spring injects the Clock bean, so tests can fix "now".
  public ExpiryValidator(Clock clock) {
    this.clock = clock;
  }

  @Override
  public boolean isValid(PostPaymentRequest request, ConstraintValidatorContext context) {
    Integer month = request.expiryMonth();
    Integer year = request.expiryYear();
    if (month == null || year == null || month < 1 || month > 12 || year < 1000 || year > 9999) {
      return true; // reported by the field-level constraints, e.g. "must be a 4-digit year"
    }

    boolean valid = !YearMonth.of(year, month).isBefore(YearMonth.now(clock));
    if (!valid) {
      // Attach the error to expiry_year so it reads like the other field errors.
      context.disableDefaultConstraintViolation();
      context.buildConstraintViolationWithTemplate(context.getDefaultConstraintMessageTemplate())
          .addPropertyNode("expiryYear")
          .addConstraintViolation();
    }
    return valid;
  }
}
