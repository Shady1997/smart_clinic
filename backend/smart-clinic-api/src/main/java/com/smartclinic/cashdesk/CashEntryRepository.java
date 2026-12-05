package com.smartclinic.cashdesk;

import org.springframework.data.mongodb.repository.MongoRepository;

import java.util.Collection;
import java.util.List;
import java.util.Optional;

public interface CashEntryRepository extends MongoRepository<CashEntry, String> {
    List<CashEntry> findByClinicIdAndBusinessDateOrderByRecordedAtAsc(String clinicId, String businessDate);
    Optional<CashEntry> findByIdAndClinicId(String id, String clinicId);
    List<CashEntry> findByClinicIdAndAppointmentIdInAndVoidedFalse(String clinicId, Collection<String> appointmentIds);
}
