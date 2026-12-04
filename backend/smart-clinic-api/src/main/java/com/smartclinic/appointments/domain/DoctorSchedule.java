package com.smartclinic.appointments.domain;

import com.smartclinic.common.model.BaseDocument;
import lombok.Getter;
import lombok.Setter;
import org.springframework.data.mongodb.core.index.CompoundIndex;
import org.springframework.data.mongodb.core.mapping.Document;

import java.time.DayOfWeek;
import java.time.LocalDate;
import java.time.LocalTime;
import java.util.ArrayList;
import java.util.List;

/** A doctor's weekly working hours at one clinic (times are in the clinic's time zone). */
@Getter
@Setter
@Document("doctor_schedules")
@CompoundIndex(name = "clinic_doctor", def = "{'clinicId': 1, 'doctorId': 1}", unique = true)
public class DoctorSchedule extends BaseDocument {
    private String organizationId;
    private String clinicId;
    private String doctorId;
    private int slotMinutes = 20;
    private List<WeeklyBlock> weekly = new ArrayList<>();
    private List<TimeOff> timeOff = new ArrayList<>();
    private boolean allowPatientBooking = true;
    /** Patients can't book later than this many days ahead. */
    private int bookingWindowDays = 30;
    /** Patients can't book a slot starting sooner than this. */
    private int minNoticeMinutes = 60;
    /** Consultation fee in the clinic currency's minor units (0 = not shown / free). */
    private long consultationFeeMinor;
    /** Patients booking online must pay the fee to confirm. Staff bookings are never blocked by this. */
    private boolean requirePrepayment;
    /** Patients who cancel at least this many hours ahead are refunded automatically. */
    private int refundCutoffHours = 24;
    /** Discount (0–50 %) on the consultation fee for appointments the patient books online. 0 = none. */
    private int onlineDiscountPercent;

    @Getter @Setter
    public static class WeeklyBlock {
        private DayOfWeek day;
        private LocalTime start;
        private LocalTime end;

        /** Minutes since midnight; an end of 00:00 means "until midnight" (clinics working until 12 AM). */
        public int startMinute() { return start.toSecondOfDay() / 60; }
        public int endMinute() { return end.equals(LocalTime.MIDNIGHT) ? 24 * 60 : end.toSecondOfDay() / 60; }
    }

    @Getter @Setter
    public static class TimeOff {
        private LocalDate from;
        private LocalDate to;
        private String reason;
    }
}
