package com.smartclinic.inventory;

import org.springframework.data.mongodb.repository.MongoRepository;
import java.util.List;
import java.util.Optional;

public interface StockItemRepository extends MongoRepository<StockItem, String> {
    List<StockItem> findByClinicIdAndArchivedFalseOrderByNameAsc(String clinicId);
    Optional<StockItem> findByIdAndClinicId(String id, String clinicId);
    boolean existsByClinicIdAndNameIgnoreCaseAndArchivedFalse(String clinicId, String name);
}
