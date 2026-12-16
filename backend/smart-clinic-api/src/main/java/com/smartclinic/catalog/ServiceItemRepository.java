package com.smartclinic.catalog;

import org.springframework.data.mongodb.repository.MongoRepository;

import java.util.Collection;
import java.util.List;
import java.util.Optional;

public interface ServiceItemRepository extends MongoRepository<ServiceItem, String> {
    List<ServiceItem> findByClinicIdOrderByCategoryAscNameAsc(String clinicId);
    Optional<ServiceItem> findByIdAndClinicId(String id, String clinicId);
    Optional<ServiceItem> findByClinicIdAndCode(String clinicId, String code);
    List<ServiceItem> findByClinicIdAndIdIn(String clinicId, Collection<String> ids);
}
