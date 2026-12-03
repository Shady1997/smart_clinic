package com.smartclinic.billing;

import com.smartclinic.jobs.BackgroundJob;
import com.smartclinic.jobs.JobHandler;
import com.smartclinic.payments.domain.PaymentPurpose;
import com.smartclinic.payments.domain.PaymentTransaction;
import com.smartclinic.payments.service.PaymentPurposeHandler;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/** Subscription lifecycle jobs and the payment handler for subscription invoices. */
@Configuration
public class SubscriptionJobs {
    public static final String REMIND = "SUBSCRIPTION_REMIND";
    public static final String PERIOD_END = "SUBSCRIPTION_PERIOD_END";
    public static final String GRACE_END = "SUBSCRIPTION_GRACE_END";

    @Bean
    JobHandler subscriptionRemind(SubscriptionService s) {
        return handler(REMIND, j -> s.remind(j.getPayload().get("organizationId"), Long.parseLong(j.getPayload().get("periodEnd"))));
    }

    @Bean
    JobHandler subscriptionPeriodEnd(SubscriptionService s) {
        return handler(PERIOD_END, j -> s.periodEnded(j.getPayload().get("organizationId"), Long.parseLong(j.getPayload().get("periodEnd"))));
    }

    @Bean
    JobHandler subscriptionGraceEnd(SubscriptionService s) {
        return handler(GRACE_END, j -> s.graceEnded(j.getPayload().get("organizationId"), Long.parseLong(j.getPayload().get("graceUntil"))));
    }

    @Bean
    PaymentPurposeHandler subscriptionPayments(SubscriptionService s) {
        return new PaymentPurposeHandler() {
            @Override public PaymentPurpose purpose() { return PaymentPurpose.SUBSCRIPTION; }
            @Override public void onPaid(PaymentTransaction p, boolean afterExpiry) { s.invoicePaid(p.getReferenceId()); }
            @Override public void onFailed(PaymentTransaction p) { s.invoiceVoid(p.getReferenceId()); }
            @Override public void onExpired(PaymentTransaction p) { s.invoiceVoid(p.getReferenceId()); }
        };
    }

    private static JobHandler handler(String type, java.util.function.Consumer<BackgroundJob> body) {
        return new JobHandler() {
            @Override public String type() { return type; }
            @Override public void handle(BackgroundJob job) { body.accept(job); }
        };
    }
}
