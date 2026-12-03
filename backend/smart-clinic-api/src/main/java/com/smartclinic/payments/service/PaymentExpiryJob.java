package com.smartclinic.payments.service;

import com.smartclinic.jobs.BackgroundJob;
import com.smartclinic.jobs.JobHandler;
import org.springframework.stereotype.Component;

/** Runs when a checkout's hold time is over: re-checks with the provider, then expires the payment. */
@Component
public class PaymentExpiryJob implements JobHandler {
    public static final String TYPE = "PAYMENT_EXPIRY";
    private final PaymentService payments;

    public PaymentExpiryJob(PaymentService payments) { this.payments = payments; }

    @Override public String type() { return TYPE; }

    @Override
    public void handle(BackgroundJob job) {
        payments.expireIfUnpaid(job.getPayload().get("paymentId"));
    }
}
