package com.smartclinic.cashdesk;

import org.springframework.data.mongodb.repository.MongoRepository;

import java.util.Optional;

public interface DayCloseRepository extends MongoRepository<DayClose, String> {
    Optional<DayClose> findByClinicIdAndBusinessDate(String clinicId, String businessDate);
}
