package com.checkout.payment.gateway.enums;

/**
 * ISO 4217 currencies accepted by the gateway (the challenge asks for no more than three).
 *
 * <p>The JSON value is the code itself ("GBP"). Anything else, including lowercase ("gbp") or a
 * number, is rejected with 400 when the request is read; numbers are never mapped to a constant.
 */
public enum Currency {
  GBP,
  USD,
  EUR
}
