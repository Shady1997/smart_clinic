package com.smartclinic.chat.service;

import com.smartclinic.payments.domain.PaymentPurpose;
import com.smartclinic.payments.domain.PaymentTransaction;
import com.smartclinic.payments.service.PaymentPurposeHandler;
import com.smartclinic.payments.service.PaymentService;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.stereotype.Component;

/** Verified payment → open the chat. Failed/expired → cancel it. Paid but can't open (blocked meanwhile) → refund. */
@Component
public class UrgentChatPaymentHandler implements PaymentPurposeHandler {
    private final ChatService chats;
    private final ObjectProvider<PaymentService> payments;

    public UrgentChatPaymentHandler(ChatService chats, ObjectProvider<PaymentService> payments) {
        this.chats = chats;
        this.payments = payments;
    }

    @Override public PaymentPurpose purpose() { return PaymentPurpose.URGENT_CHAT; }

    @Override
    public void onPaid(PaymentTransaction p, boolean afterExpiry) {
        if (!chats.activate(p.getReferenceId())) {
            payments.getObject().refund(null, p, null, "CHAT_COULD_NOT_OPEN");
        }
    }

    @Override public void onFailed(PaymentTransaction p) { chats.cancelUnpaid(p.getReferenceId()); }
    @Override public void onExpired(PaymentTransaction p) { chats.cancelUnpaid(p.getReferenceId()); }
}
