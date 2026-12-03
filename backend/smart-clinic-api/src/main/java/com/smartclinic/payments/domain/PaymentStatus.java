package com.smartclinic.payments.domain;

/** Forward-only states. Only a verified provider event (or a verified status query) may set PAID. */
public enum PaymentStatus { CREATED, PENDING, PAID, FAILED, EXPIRED, REFUNDED, PARTIALLY_REFUNDED }
