package com.checkout.payment.gateway.model;

/**
 * ISO 4217 currencies accepted by the gateway. The challenge asks for no more than three.
 */
public final class SupportedCurrencies {

  public static final String REGEX = "GBP|USD|EUR";
  public static final String LIST = "GBP, USD, EUR";

  private SupportedCurrencies() {
  }
}
