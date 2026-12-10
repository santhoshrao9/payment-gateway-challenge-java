package com.checkout.payment.gateway.model;

import io.swagger.v3.oas.annotations.media.Schema;

/** Returned with 404, 409 and 502. */
public record ErrorResponse(
    @Schema(description = "What went wrong, and whether a retry is safe") String message) {
}
