package com.checkout.payment.gateway.controller;

import static org.hamcrest.Matchers.containsInAnyOrder;
import static org.hamcrest.Matchers.hasItem;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.web.servlet.MockMvc;

/**
 * The OpenAPI document (served to Swagger UI) lists every status code the API returns, with the
 * right body for each, so the documentation can't silently drift from the behaviour.
 */
@SpringBootTest
@AutoConfigureMockMvc
class ApiDocumentationTest {

  private static final String POST = "$.paths['/payments'].post";
  private static final String GET = "$.paths['/payments/{id}'].get";
  private static final String SCHEMAS = "#/components/schemas/";

  @Autowired
  private MockMvc mvc;

  @Test
  void postDocumentsEverySuccessAndErrorResponse() throws Exception {
    mvc.perform(get("/v3/api-docs"))
        .andExpect(status().isOk())
        .andExpect(jsonPath(POST + ".responses.keys()").value(
            containsInAnyOrder("200", "201", "202", "400", "409", "502")))
        .andExpect(jsonPath(POST + ".responses['201'].content['application/json'].schema.$ref")
            .value(SCHEMAS + "PaymentResponse"))
        .andExpect(jsonPath(POST + ".responses['202'].content['application/json'].schema.$ref")
            .value(SCHEMAS + "PaymentResponse"))
        .andExpect(jsonPath(POST + ".responses['400'].content['application/json'].schema.$ref")
            .value(SCHEMAS + "RejectedPaymentResponse"))
        .andExpect(jsonPath(POST + ".responses['409'].content['application/json'].schema.$ref")
            .value(SCHEMAS + "ErrorResponse"))
        .andExpect(jsonPath(POST + ".responses['502'].content['application/json'].schema.$ref")
            .value(SCHEMAS + "ErrorResponse"))
        .andExpect(jsonPath(POST + ".responses['201'].headers.Location").exists());
  }

  @Test
  void postDocumentsTheRequiredIdempotencyKeyHeader() throws Exception {
    mvc.perform(get("/v3/api-docs"))
        .andExpect(jsonPath(POST + ".parameters[?(@.name == 'Idempotency-Key')].in")
            .value(hasItem("header")))
        .andExpect(jsonPath(POST + ".parameters[?(@.name == 'Idempotency-Key')].required")
            .value(hasItem(true)));
  }

  @Test
  void getDocumentsFoundAndNotFound() throws Exception {
    mvc.perform(get("/v3/api-docs"))
        .andExpect(jsonPath(GET + ".responses.keys()").value(containsInAnyOrder("200", "404")))
        .andExpect(jsonPath(GET + ".responses['404'].content['application/json'].schema.$ref")
            .value(SCHEMAS + "ErrorResponse"));
  }

  @Test
  void requestSchemaUsesSnakeCaseAndMarksEveryFieldRequired() throws Exception {
    mvc.perform(get("/v3/api-docs"))
        .andExpect(jsonPath("$.components.schemas.PostPaymentRequest.required").value(
            containsInAnyOrder("card_number", "expiry_month", "expiry_year", "currency",
                "amount", "cvv")));
  }
}
