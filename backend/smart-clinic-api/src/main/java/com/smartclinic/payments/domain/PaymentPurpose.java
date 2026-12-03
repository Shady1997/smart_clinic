package com.smartclinic.payments.domain;

/** What the money is for. Each purpose has a handler that reacts to paid / failed / expired / refunded. */
public enum PaymentPurpose { APPOINTMENT_PREPAYMENT, URGENT_CHAT, SUBSCRIPTION }
