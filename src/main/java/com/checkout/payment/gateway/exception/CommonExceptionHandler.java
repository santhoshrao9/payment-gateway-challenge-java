package com.checkout.payment.gateway.exception;

import com.checkout.payment.gateway.controller.PaymentGatewayController;
import com.checkout.payment.gateway.model.ErrorResponse;
import com.checkout.payment.gateway.model.RejectedPaymentResponse;
import com.fasterxml.jackson.databind.JsonMappingException;
import com.fasterxml.jackson.databind.exc.MismatchedInputException;
import java.util.Arrays;
import java.util.List;
import java.util.stream.Collectors;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.MissingRequestHeaderException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.method.annotation.MethodArgumentTypeMismatchException;

@RestControllerAdvice
public class CommonExceptionHandler {

  /** A request that fails validation is Rejected: no payment is created, the bank is not called. */
  @ExceptionHandler(MethodArgumentNotValidException.class)
  public ResponseEntity<RejectedPaymentResponse> handleInvalidRequest(
      MethodArgumentNotValidException ex) {
    List<String> errors = ex.getBindingResult().getFieldErrors().stream()
        .map(error -> toSnakeCase(error.getField()) + ": " + error.getDefaultMessage())
        .sorted()
        .collect(Collectors.toList());
    return ResponseEntity.badRequest().body(new RejectedPaymentResponse(errors));
  }

  /** Malformed JSON or a value of the wrong type (e.g. "amount": "ten"). */
  @ExceptionHandler(HttpMessageNotReadableException.class)
  public ResponseEntity<RejectedPaymentResponse> handleUnreadableRequest(
      HttpMessageNotReadableException ex) {
    String error = "request body is missing or malformed";
    if (ex.getCause() instanceof JsonMappingException mapping && !mapping.getPath().isEmpty()) {
      String field = mapping.getPath().stream()
          .map(JsonMappingException.Reference::getFieldName)
          .collect(Collectors.joining("."));
      error = field + ": " + invalidValueMessage(mapping);
    }
    return ResponseEntity.badRequest().body(new RejectedPaymentResponse(List.of(error)));
  }

  /** Without an Idempotency-Key a retry could double charge, so the payment is not attempted. */
  @ExceptionHandler(MissingRequestHeaderException.class)
  public ResponseEntity<RejectedPaymentResponse> handleMissingHeader(
      MissingRequestHeaderException ex) {
    return ResponseEntity.badRequest().body(
        new RejectedPaymentResponse(List.of(ex.getHeaderName() + ": header is required")));
  }

  @ExceptionHandler(InvalidIdempotencyKeyException.class)
  public ResponseEntity<RejectedPaymentResponse> handleInvalidIdempotencyKey(
      InvalidIdempotencyKeyException ex) {
    return ResponseEntity.badRequest().body(new RejectedPaymentResponse(
        List.of(PaymentGatewayController.IDEMPOTENCY_KEY_HEADER + ": " + ex.getMessage())));
  }

  @ExceptionHandler({PaymentNotFoundException.class, MethodArgumentTypeMismatchException.class})
  public ResponseEntity<ErrorResponse> handleNotFound() {
    return error(HttpStatus.NOT_FOUND, "Payment not found");
  }

  @ExceptionHandler(BankUnavailableException.class)
  public ResponseEntity<ErrorResponse> handleBankUnavailable() {
    return error(HttpStatus.BAD_GATEWAY,
        "The acquiring bank is unavailable. The payment was not processed and can be retried.");
  }

  @ExceptionHandler(IdempotencyConflictException.class)
  public ResponseEntity<ErrorResponse> handleIdempotencyConflict(IdempotencyConflictException ex) {
    return error(HttpStatus.CONFLICT, ex.getMessage());
  }

  private static ResponseEntity<ErrorResponse> error(HttpStatus status, String message) {
    return ResponseEntity.status(status).body(new ErrorResponse(message));
  }

  /** For an enum field (currency) list the accepted values; otherwise the type was wrong. */
  private static String invalidValueMessage(JsonMappingException mapping) {
    if (mapping instanceof MismatchedInputException mismatch
        && mismatch.getTargetType() != null && mismatch.getTargetType().isEnum()) {
      return "must be one of " + Arrays.stream(mismatch.getTargetType().getEnumConstants())
          .map(Object::toString)
          .collect(Collectors.joining(", "));
    }
    return "invalid value";
  }

  /** Report errors with the JSON field names the merchant sent (expiryYear -> expiry_year). */
  private static String toSnakeCase(String field) {
    return field.replaceAll("([A-Z])", "_$1").toLowerCase();
  }
}
