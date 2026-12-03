package com.smartclinic.appointments.domain;

/** PENDING_PAYMENT holds the slot while the patient completes an online prepayment. */
public enum AppointmentStatus { PENDING_PAYMENT, BOOKED, CHECKED_IN, COMPLETED, CANCELLED, NO_SHOW }
