package com.smartclinic.loyalty;

import org.springframework.data.mongodb.repository.MongoRepository;

import java.util.List;

public interface LoyaltyTransactionRepository extends MongoRepository<LoyaltyTransaction, String> {
    List<LoyaltyTransaction> findByClinicIdAndPatientIdOrderByCreatedAtAsc(String clinicId, String patientId);
    List<LoyaltyTransaction> findByClinicIdAndAppointmentId(String clinicId, String appointmentId);
    List<LoyaltyTransaction> findByClinicIdAndCashEntryId(String clinicId, String cashEntryId);
    List<LoyaltyTransaction> findByReversesId(String reversesId);
}
