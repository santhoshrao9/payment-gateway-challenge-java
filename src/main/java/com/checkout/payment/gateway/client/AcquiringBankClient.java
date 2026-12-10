package com.checkout.payment.gateway.client;

import com.checkout.payment.gateway.exception.BankOutcomeUnknownException;
import com.checkout.payment.gateway.exception.BankUnavailableException;

/**
 * Sends a payment to the acquiring bank for authorisation.
 */
public interface AcquiringBankClient {

  /**
   * @return the bank's decision (authorised or declined)
   * @throws BankUnavailableException the bank did not process the payment; safe to retry
   * @throws BankOutcomeUnknownException the bank's answer was lost; it may have processed it
   */
  BankPaymentResponse authorize(BankPaymentRequest request);
}
