package com.smartclinic.clinical.repo;

import com.smartclinic.clinical.domain.ExamOrder;
import org.springframework.data.mongodb.repository.MongoRepository;

import java.util.List;
import java.util.Optional;

public interface ExamOrderRepository extends MongoRepository<ExamOrder, String> {
    Optional<ExamOrder> findByIdAndClinicId(String id, String clinicId);
    List<ExamOrder> findByClinicIdAndPatientIdOrderByOrderedAtDesc(String clinicId, String patientId);
    List<ExamOrder> findByClinicIdAndVisitIdOrderByOrderedAtAsc(String clinicId, String visitId);
    List<ExamOrder> findTop200ByClinicIdAndStatusOrderByOrderedAtAsc(String clinicId, ExamOrder.Status status);
    List<ExamOrder> findTop200ByClinicIdAndStatusAndResultedAtAfterOrderByResultedAtDesc(String clinicId, ExamOrder.Status status, java.time.Instant after);
}
