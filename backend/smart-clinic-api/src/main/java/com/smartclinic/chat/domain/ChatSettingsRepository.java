package com.smartclinic.chat.domain;

import org.springframework.data.mongodb.repository.MongoRepository;

import java.util.List;
import java.util.Optional;

public interface ChatSettingsRepository extends MongoRepository<ChatSettings, String> {
    Optional<ChatSettings> findByClinicIdAndDoctorId(String clinicId, String doctorId);
    List<ChatSettings> findByClinicIdAndEnabledTrue(String clinicId);
}
