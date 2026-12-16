package com.smartclinic.appointments.domain;

import com.smartclinic.common.model.BaseDocument;
import lombok.Getter;
import lombok.Setter;
import org.springframework.data.mongodb.core.index.CompoundIndex;
import org.springframework.data.mongodb.core.index.CompoundIndexes;
import org.springframework.data.mongodb.core.index.Indexed;
import org.springframework.data.mongodb.core.mapping.Document;

import java.time.Instant;

/**
 * Double-booking guard: slotKey = doctorId|startEpochSecond, unique and sparse. It is set while the
 * appointment holds the time (BOOKED, CHECKED_IN, COMPLETED) and removed on cancellation or no-show.
 * Because it uses the doctor's global user id, a doctor can't be double-booked across clinics either,
 * and two concurrent requests for one slot can't both succeed — the database rejects the second.
 */
@Getter
@Setter
@Document("appointments")
@CompoundIndexes({
        @CompoundIndex(name = "clinic_start", def = "{'clinicId': 1, 'startAt': 1}"),
        @CompoundIndex(name = "doctor_start", def = "{'doctorId': 1, 'startAt': 1}"),
        @CompoundIndex(name = "patient_start", def = "{'patientId': 1, 'startAt': -1}")
})
public class Appointment extends BaseDocument {
    public enum Source { STAFF, PATIENT_PORTAL }

    private String organizationId;
    private String clinicId;
    private String clinicName;
    private String patientId;
    private String patientName;
    private String medicalRecordNumber;
    private String doctorId;
    private String doctorName;
    private Instant startAt;
    private Instant endAt;
    private String timezone;
    private String reason;
    private AppointmentStatus status = AppointmentStatus.BOOKED;
    private Source source;
    @Indexed(unique = true, sparse = true)
    private String slotKey;
    private String bookedBy;
    private Instant checkedInAt;
    /** Number on the waiting-room screen, given at check-in, per clinic and day (1, 2, 3…). */
    private Integer queueNumber;
    /** When reception called the patient in, and to which room. */
    private Instant calledAt;
    private String room;
    private Instant cancelledAt;
    private String cancelledBy;
    private String cancelReason;
    private String visitId;
    /** Price snapshot for online bookings: the doctor's fee, the online discount and what the patient pays. */
    private Long feeMinor;
    private Integer onlineDiscountPercent;
    private Long priceMinor;
    private String currency;
    /** Points the patient used for this appointment, and the discount they gave (already taken off priceMinor). */
    private Integer pointsRedeemed;
    private Long pointsDiscountMinor;
}
