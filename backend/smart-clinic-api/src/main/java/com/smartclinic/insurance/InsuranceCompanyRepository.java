package com.smartclinic.insurance;

import org.springframework.data.mongodb.repository.MongoRepository;
import java.util.List;
import java.util.Optional;

public interface InsuranceCompanyRepository extends MongoRepository<InsuranceCompany, String> {
    List<InsuranceCompany> findByClinicIdOrderByNameAsc(String clinicId);
    Optional<InsuranceCompany> findByIdAndClinicId(String id, String clinicId);
    boolean existsByClinicIdAndNameIgnoreCase(String clinicId, String name);
}
