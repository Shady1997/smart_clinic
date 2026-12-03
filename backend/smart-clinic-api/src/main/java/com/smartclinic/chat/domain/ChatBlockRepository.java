package com.smartclinic.chat.domain;

import org.springframework.data.mongodb.repository.MongoRepository;

import java.util.List;
import java.util.Optional;

public interface ChatBlockRepository extends MongoRepository<ChatBlock, String> {
    Optional<ChatBlock> findFirstByClinicIdAndDoctorIdAndPatientIdAndActiveTrue(String clinicId, String doctorId, String patientId);
    List<ChatBlock> findByClinicIdAndDoctorIdAndActiveTrue(String clinicId, String doctorId);
}
