package com.smartclinic.chat.domain;

import org.springframework.data.mongodb.repository.MongoRepository;

import java.util.Collection;
import java.util.List;
import java.util.Optional;

public interface ChatSessionRepository extends MongoRepository<ChatSession, String> {
    Optional<ChatSession> findByIdAndClinicIdAndDoctorId(String id, String clinicId, String doctorId);
    Optional<ChatSession> findByIdAndPatientUserId(String id, String patientUserId);
    List<ChatSession> findByClinicIdAndDoctorIdOrderByLastMessageAtDesc(String clinicId, String doctorId);
    List<ChatSession> findByPatientUserIdOrderByCreatedAtDesc(String patientUserId);
    List<ChatSession> findByClinicIdAndDoctorIdAndPatientIdAndStatusIn(String clinicId, String doctorId, String patientId, Collection<ChatStatus> statuses);
}
