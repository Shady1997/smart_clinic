package com.smartclinic.appointments.repo;

import com.smartclinic.appointments.domain.Appointment;
import org.springframework.data.mongodb.repository.MongoRepository;

import java.time.Instant;
import java.util.List;
import java.util.Optional;

public interface AppointmentRepository extends MongoRepository<Appointment, String> {
    Optional<Appointment> findByIdAndClinicId(String id, String clinicId);
    List<Appointment> findByClinicIdAndStartAtBetweenOrderByStartAtAsc(String clinicId, Instant from, Instant to);
    List<Appointment> findByClinicIdAndPatientIdOrderByStartAtDesc(String clinicId, String patientId);
    List<Appointment> findByPatientIdOrderByStartAtDesc(String patientId);
    /** Across all clinics: any time the doctor is already committed. */
    List<Appointment> findByDoctorIdAndStartAtBetweenAndSlotKeyIsNotNull(String doctorId, Instant from, Instant to);
}
