package com.smartclinic.appointments.repo;

import com.smartclinic.appointments.domain.DoctorSchedule;
import org.springframework.data.mongodb.repository.MongoRepository;

import java.util.List;
import java.util.Optional;

public interface DoctorScheduleRepository extends MongoRepository<DoctorSchedule, String> {
    Optional<DoctorSchedule> findByClinicIdAndDoctorId(String clinicId, String doctorId);
    List<DoctorSchedule> findByClinicId(String clinicId);
}
