package com.smartclinic.imports;

import com.smartclinic.appointments.domain.Appointment;
import com.smartclinic.appointments.domain.AppointmentStatus;
import com.smartclinic.appointments.service.ScheduleService;
import com.smartclinic.audit.AuditOutcome;
import com.smartclinic.audit.AuditService;
import com.smartclinic.authorization.TenantContext;
import com.smartclinic.common.error.BusinessException;
import com.smartclinic.common.error.ErrorCode;
import com.smartclinic.common.model.Digits;
import com.smartclinic.patients.domain.Gender;
import com.smartclinic.patients.domain.PatientClinicLink;
import com.smartclinic.patients.service.PatientService;
import com.smartclinic.tenancy.repo.ClinicRepository;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.data.mongodb.core.MongoTemplate;
import org.springframework.data.mongodb.core.query.Criteria;
import org.springframework.data.mongodb.core.query.Query;
import org.springframework.stereotype.Service;

import java.io.IOException;
import java.time.*;
import java.time.format.DateTimeFormatter;
import java.time.format.DateTimeParseException;
import java.util.*;

/**
 * Moving from another system: patients and appointments from an Excel (.xlsx) or CSV file. Preview first (every
 * row checked, nothing saved), then import. Patients go through the normal registration rules (national ID check,
 * duplicate detection); likely duplicates are skipped and listed, never merged silently.
 */
@Service
public class ImportService {
    public enum Kind { PATIENTS, APPOINTMENTS }
    public record RowResult(int line, String status, String message, String name) {}
    public record Report(Kind kind, boolean committed, int rows, int ok, int skipped, int errors, Set<String> columns, List<RowResult> results) {}

    static final Map<String, List<String>> PATIENT_COLUMNS = new LinkedHashMap<>();
    static final Map<String, List<String>> APPOINTMENT_COLUMNS = new LinkedHashMap<>();
    static {
        PATIENT_COLUMNS.put("fullName", List.of("full name", "name", "patient name", "patient", "الاسم", "اسم المريض", "الاسم بالكامل"));
        PATIENT_COLUMNS.put("phone", List.of("phone", "mobile", "phone number", "telephone", "الهاتف", "الموبايل", "رقم الهاتف", "التليفون", "المحمول"));
        PATIENT_COLUMNS.put("email", List.of("email", "e-mail", "البريد", "البريد الإلكتروني"));
        PATIENT_COLUMNS.put("dateOfBirth", List.of("date of birth", "dob", "birth date", "birthdate", "تاريخ الميلاد"));
        PATIENT_COLUMNS.put("gender", List.of("gender", "sex", "النوع", "الجنس"));
        PATIENT_COLUMNS.put("nationalId", List.of("national id", "nationalid", "id number", "الرقم القومي", "رقم البطاقة"));
        PATIENT_COLUMNS.put("city", List.of("city", "المدينة", "المحافظة"));
        PATIENT_COLUMNS.put("address", List.of("address", "العنوان"));
        PATIENT_COLUMNS.put("tags", List.of("tags", "labels", "تصنيفات", "علامات"));
        APPOINTMENT_COLUMNS.put("patientPhone", List.of("phone", "patient phone", "mobile", "الهاتف", "هاتف المريض", "الموبايل"));
        APPOINTMENT_COLUMNS.put("mrn", List.of("mrn", "medical record number", "file number", "رقم الملف"));
        APPOINTMENT_COLUMNS.put("patientName", List.of("patient name", "name", "patient", "اسم المريض", "الاسم"));
        APPOINTMENT_COLUMNS.put("doctor", List.of("doctor", "doctor name", "doctor email", "الطبيب", "اسم الطبيب"));
        APPOINTMENT_COLUMNS.put("date", List.of("date", "appointment date", "التاريخ", "تاريخ الموعد"));
        APPOINTMENT_COLUMNS.put("time", List.of("time", "start time", "الوقت", "الساعة"));
        APPOINTMENT_COLUMNS.put("duration", List.of("duration", "minutes", "duration minutes", "المدة"));
        APPOINTMENT_COLUMNS.put("status", List.of("status", "الحالة"));
        APPOINTMENT_COLUMNS.put("reason", List.of("reason", "notes", "السبب", "ملاحظات"));
    }

    private static final List<DateTimeFormatter> DATES = List.of(DateTimeFormatter.ISO_LOCAL_DATE, DateTimeFormatter.ofPattern("d/M/uuuu"),
            DateTimeFormatter.ofPattern("d-M-uuuu"), DateTimeFormatter.ofPattern("d.M.uuuu"));

    private final PatientService patients;
    private final ScheduleService schedules;
    private final ClinicRepository clinics;
    private final MongoTemplate mongo;
    private final AuditService audit;

    public ImportService(PatientService patients, ScheduleService schedules, ClinicRepository clinics, MongoTemplate mongo, AuditService audit) {
        this.patients = patients;
        this.schedules = schedules;
        this.clinics = clinics;
        this.mongo = mongo;
        this.audit = audit;
    }

    public Report run(TenantContext ctx, Kind kind, String filename, byte[] bytes, boolean commit) {
        if (bytes == null || bytes.length == 0) throw invalid("Choose a file.");
        if (bytes.length > 10 * 1024 * 1024) throw invalid("The file is larger than 10 MB. Split it into smaller files.");
        var columns = kind == Kind.PATIENTS ? PATIENT_COLUMNS : APPOINTMENT_COLUMNS;
        List<Map<String, String>> rows;
        Set<String> found;
        try {
            rows = TableReader.read(filename, bytes, columns);
            found = TableReader.recognised(filename, bytes, columns);
        } catch (IOException | RuntimeException e) {
            throw invalid("This file can't be read. Save it as Excel (.xlsx) or CSV (UTF-8) and try again.");
        }
        if (kind == Kind.PATIENTS && !found.contains("fullName")) throw invalid("No name column was found. The first row must have the column names, e.g. Name, Phone, Date of birth.");
        if (kind == Kind.APPOINTMENTS && (!found.contains("date") || !found.contains("time") || !(found.contains("patientPhone") || found.contains("mrn")))) {
            throw invalid("Appointments need the columns Date, Time and the patient's Phone or MRN.");
        }
        List<RowResult> results = new ArrayList<>();
        for (var row : rows) results.add(kind == Kind.PATIENTS ? patientRow(ctx, row, commit) : appointmentRow(ctx, row, commit));
        int ok = (int) results.stream().filter(r -> r.status().equals("OK")).count();
        int skipped = (int) results.stream().filter(r -> r.status().equals("SKIPPED")).count();
        int errors = results.size() - ok - skipped;
        if (commit) {
            audit.record("IMPORT_" + kind.name(), "Import", null, AuditOutcome.SUCCESS, Map.of("rows", rows.size(), "imported", ok, "skipped", skipped, "errors", errors));
        }
        return new Report(kind, commit, rows.size(), ok, skipped, errors, found, results);
    }

    private RowResult patientRow(TenantContext ctx, Map<String, String> row, boolean commit) {
        int line = Integer.parseInt(row.get("_line"));
        String name = row.get("fullName");
        try {
            if (name == null || name.length() < 2) return new RowResult(line, "ERROR", "Name is missing.", name);
            LocalDate dob = date(row.get("dateOfBirth"));
            if (row.get("dateOfBirth") != null && dob == null) return new RowResult(line, "ERROR", "Date of birth not understood (use 2001-03-25 or 25/03/2001).", name);
            Gender gender = gender(row.get("gender"));
            String phone = row.get("phone") == null ? null : Digits.toAscii(row.get("phone")).replaceAll("[^0-9+]", "");
            if (phone != null && phone.length() < 7) return new RowResult(line, "ERROR", "Phone number looks incomplete.", name);
            if (!commit) return new RowResult(line, "OK", null, name);
            var input = new PatientService.PatientInput(name, phone, row.get("email"), dob, gender, row.get("nationalId"), row.get("city"),
                    row.get("address"), null, null, null, false, null);
            var view = patients.register(ctx, input);
            if (row.get("tags") != null) patients.setTags(ctx, view.id(), Arrays.asList(row.get("tags").split("[;,،]")));
            return new RowResult(line, "OK", view.medicalRecordNumber(), name);
        } catch (BusinessException e) {
            boolean dup = e.code() == ErrorCode.POSSIBLE_DUPLICATE_PATIENT || e.code() == ErrorCode.PATIENT_ALREADY_LINKED;
            return new RowResult(line, dup ? "SKIPPED" : "ERROR", dup ? "Already registered (or very similar) — skipped." : e.getMessage(), name);
        }
    }

    private RowResult appointmentRow(TenantContext ctx, Map<String, String> row, boolean commit) {
        int line = Integer.parseInt(row.get("_line"));
        String who = Optional.ofNullable(row.get("patientName")).orElse(row.get("patientPhone"));
        LocalDate date = date(row.get("date"));
        LocalTime time = time(row.get("time"));
        if (date == null) return new RowResult(line, "ERROR", "Date not understood.", who);
        if (time == null) return new RowResult(line, "ERROR", "Time not understood (use 14:30 or 2:30 PM).", who);
        PatientClinicLink link = findPatient(ctx, row);
        if (link == null) return new RowResult(line, "ERROR", "Patient not found in this clinic — import patients first.", who);
        who = link.getDemographics().getFullName();
        var doctor = findDoctor(ctx, row.get("doctor"));
        if (doctor == null) return new RowResult(line, "ERROR", "Doctor not found. Use the doctor's name as shown in Smart Clinic.", who);
        int minutes;
        try { minutes = row.get("duration") == null ? 15 : Integer.parseInt(Digits.toAscii(row.get("duration")).replaceAll("\\D", "")); }
        catch (NumberFormatException e) { return new RowResult(line, "ERROR", "Duration must be minutes, e.g. 20.", who); }
        if (minutes < 5 || minutes > 480) return new RowResult(line, "ERROR", "Duration must be between 5 and 480 minutes.", who);
        AppointmentStatus status = status(row.get("status"), date);
        if (status == null) return new RowResult(line, "ERROR", "Status must be booked, completed, cancelled or no-show.", who);
        if (!commit) return new RowResult(line, "OK", null, who);
        var clinic = clinics.findById(ctx.clinicId()).orElseThrow();
        ZoneId zone = ZoneId.of(clinic.getTimezone() == null ? "Africa/Cairo" : clinic.getTimezone());
        Instant start = date.atTime(time).atZone(zone).toInstant();
        var a = new Appointment();
        a.setOrganizationId(ctx.organizationId());
        a.setClinicId(ctx.clinicId());
        a.setClinicName(clinic.getName());
        a.setPatientId(link.getPatientId());
        a.setPatientName(who);
        a.setMedicalRecordNumber(link.getMedicalRecordNumber());
        a.setDoctorId(doctor.userId());
        a.setDoctorName(doctor.displayName());
        a.setStartAt(start);
        a.setEndAt(start.plusSeconds(minutes * 60L));
        a.setTimezone(zone.getId());
        a.setReason(row.get("reason"));
        a.setStatus(status);
        a.setSource(Appointment.Source.STAFF);
        a.setBookedBy(ctx.userId());
        if (status == AppointmentStatus.BOOKED || status == AppointmentStatus.COMPLETED) a.setSlotKey(a.getDoctorId() + "|" + start.getEpochSecond());
        try {
            mongo.insert(a);
        } catch (DuplicateKeyException e) {
            return new RowResult(line, "SKIPPED", "The doctor already has an appointment at this time — skipped.", who);
        }
        return new RowResult(line, "OK", null, who);
    }

    private PatientClinicLink findPatient(TenantContext ctx, Map<String, String> row) {
        Criteria c = Criteria.where("clinicId").is(ctx.clinicId()).and("status").is("ACTIVE");
        if (row.get("mrn") != null) {
            var l = mongo.findOne(new Query(Criteria.where("clinicId").is(ctx.clinicId()).and("status").is("ACTIVE")
                    .and("medicalRecordNumber").is(row.get("mrn").toUpperCase(Locale.ROOT))), PatientClinicLink.class);
            if (l != null) return l;
        }
        if (row.get("patientPhone") != null) {
            String digits = Digits.toAscii(row.get("patientPhone")).replaceAll("[^0-9]", "");
            if (digits.length() >= 7) {
                var list = mongo.find(new Query(c.and("demographics.phone").regex(java.util.regex.Pattern.quote(digits.substring(digits.length() - 9)) + "$")), PatientClinicLink.class);
                if (list.size() == 1) return list.get(0);
            }
        }
        return null;
    }

    private ScheduleService.DoctorView findDoctor(TenantContext ctx, String name) {
        var doctors = schedules.doctors(ctx.clinicId());
        if (name == null) return doctors.size() == 1 ? doctors.get(0) : null;
        String k = TableReader.key(name).replace("dr", "").replace("د", "");
        return doctors.stream().filter(d -> d.displayName() != null && TableReader.key(d.displayName()).replace("dr", "").replace("د", "").contains(k))
                .findFirst().orElse(null);
    }

    static LocalDate date(String s) {
        if (s == null) return null;
        String v = Digits.toAscii(s).trim();
        if (v.length() > 10 && v.charAt(10) == 'T') v = v.substring(0, 10);
        for (var f : DATES) {
            try { return LocalDate.parse(v, f); } catch (DateTimeParseException ignored) { }
        }
        return null;
    }

    static LocalTime time(String s) {
        if (s == null) return null;
        String v = Digits.toAscii(s).trim().toUpperCase(Locale.ROOT).replace("ص", "AM").replace("م", "PM");
        if (v.contains("T")) v = v.substring(v.indexOf('T') + 1);
        for (String p : List.of("H:mm", "H:mm:ss", "h:mm a", "h:mma", "h a")) {
            try { return LocalTime.parse(v, DateTimeFormatter.ofPattern(p, Locale.ENGLISH)); } catch (DateTimeParseException ignored) { }
        }
        return null;
    }

    static Gender gender(String s) {
        if (s == null) return Gender.UNSPECIFIED;
        String v = s.trim().toLowerCase(Locale.ROOT);
        if (v.startsWith("m") || v.equals("ذكر") || v.equals("ذ")) return Gender.MALE;
        if (v.startsWith("f") || v.equals("أنثى") || v.equals("انثى") || v.equals("أ")) return Gender.FEMALE;
        return Gender.UNSPECIFIED;
    }

    static AppointmentStatus status(String s, LocalDate date) {
        if (s == null || s.isBlank()) return date.isBefore(LocalDate.now()) ? AppointmentStatus.COMPLETED : AppointmentStatus.BOOKED;
        String v = s.trim().toLowerCase(Locale.ROOT).replaceAll("[\\s_-]", "");
        return switch (v) {
            case "booked", "scheduled", "confirmed", "محجوز", "مؤكد" -> AppointmentStatus.BOOKED;
            case "completed", "done", "attended", "تم", "حضر", "مكتمل" -> AppointmentStatus.COMPLETED;
            case "cancelled", "canceled", "ملغي", "ملغى" -> AppointmentStatus.CANCELLED;
            case "noshow", "missed", "لميحضر", "غياب" -> AppointmentStatus.NO_SHOW;
            default -> null;
        };
    }

    static BusinessException invalid(String m) { return new BusinessException(ErrorCode.VALIDATION_FAILED, m); }
}
