package com.smartclinic.prescriptions.sets;

import org.springframework.data.mongodb.repository.MongoRepository;

import java.util.List;
import java.util.Optional;

public interface RxSetRepository extends MongoRepository<RxSet, String> {
    List<RxSet> findByClinicIdOrderByTimesUsedDescNameAsc(String clinicId);
    Optional<RxSet> findByIdAndClinicId(String id, String clinicId);
    boolean existsByClinicIdAndNameIgnoreCase(String clinicId, String name);
    long countByClinicId(String clinicId);
}
