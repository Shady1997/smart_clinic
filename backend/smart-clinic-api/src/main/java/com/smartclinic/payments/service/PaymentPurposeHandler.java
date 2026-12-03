package com.smartclinic.payments.service;

import com.smartclinic.payments.domain.PaymentPurpose;
import com.smartclinic.payments.domain.PaymentTransaction;

/** Business reaction to payment outcomes for one purpose. Must be idempotent. */
public interface PaymentPurposeHandler {
    PaymentPurpose purpose();
    /** afterExpiry: the money arrived after our hold expired (late payment). */
    void onPaid(PaymentTransaction p, boolean afterExpiry);
    void onFailed(PaymentTransaction p);
    void onExpired(PaymentTransaction p);
    default void onRefunded(PaymentTransaction p) {}
}
