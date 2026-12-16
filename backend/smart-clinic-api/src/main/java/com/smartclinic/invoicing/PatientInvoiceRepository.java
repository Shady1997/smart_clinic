package com.smartclinic.invoicing;

import org.springframework.data.mongodb.repository.MongoRepository;

import java.util.Collection;
import java.util.List;
import java.util.Optional;

public interface PatientInvoiceRepository extends MongoRepository<PatientInvoice, String> {
    Optional<PatientInvoice> findByIdAndClinicId(String id, String clinicId);
    List<PatientInvoice> findByClinicIdAndPatientIdOrderByCreatedAtDesc(String clinicId, String patientId);
    List<PatientInvoice> findByPatientIdAndStatusInOrderByIssuedAtDesc(String patientId, Collection<PatientInvoice.Status> statuses);
}
