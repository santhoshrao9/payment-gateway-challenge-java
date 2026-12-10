package com.checkout.payment.gateway.controller;

/** Example bodies shown in Swagger UI. They match what the API really returns. */
final class ApiExamples {

  static final String AUTHORIZED = """
      {"id":"5bb4dc32-2952-41df-a88b-ab77c1c77d12","status":"Authorized",
       "card_number_last_four":"8877","expiry_month":4,"expiry_year":2030,
       "currency":"GBP","amount":1050}""";

  static final String DECLINED = """
      {"id":"0f2a6d8e-7b1c-4e59-9d3a-2c4b6e8f1a20","status":"Declined",
       "card_number_last_four":"8112","expiry_month":4,"expiry_year":2030,
       "currency":"GBP","amount":1050}""";

  static final String PENDING = """
      {"id":"9c1e4f7a-3b2d-4a68-8e5f-7d9c0b1a2e34","status":"Pending",
       "card_number_last_four":"8877","expiry_month":4,"expiry_year":2030,
       "currency":"GBP","amount":1050}""";

  static final String REJECTED_VALIDATION = """
      {"status":"Rejected","errors":["amount: must be greater than 0",
       "cvv: must be 3-4 numeric characters"]}""";

  static final String REJECTED_CURRENCY = """
      {"status":"Rejected","errors":["currency: must be one of GBP, USD, EUR"]}""";

  static final String REJECTED_WRONG_TYPE = """
      {"status":"Rejected","errors":["amount: invalid value"]}""";

  static final String REJECTED_MISSING_KEY = """
      {"status":"Rejected","errors":["Idempotency-Key: header is required"]}""";

  static final String CONFLICT = """
      {"message":"A request with this Idempotency-Key is still being processed"}""";

  static final String BANK_UNAVAILABLE = """
      {"message":"The acquiring bank is unavailable. The payment was not processed and can be retried."}""";

  static final String NOT_FOUND = """
      {"message":"Payment not found"}""";

  private ApiExamples() {
  }
}
