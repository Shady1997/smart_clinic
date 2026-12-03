package com.smartclinic.clinical.repo;

import com.smartclinic.clinical.domain.VisitAmendment;
import org.springframework.data.mongodb.repository.MongoRepository;

import java.util.List;

public interface VisitAmendmentRepository extends MongoRepository<VisitAmendment, String> {
    List<VisitAmendment> findByClinicIdAndVisitIdOrderBySequenceAsc(String clinicId, String visitId);
}
