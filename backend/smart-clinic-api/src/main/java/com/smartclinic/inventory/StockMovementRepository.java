package com.smartclinic.inventory;

import org.springframework.data.mongodb.repository.MongoRepository;
import java.util.List;
import java.util.Optional;

public interface StockMovementRepository extends MongoRepository<StockMovement, String> {
    List<StockMovement> findTop100ByClinicIdAndItemIdOrderByAtDesc(String clinicId, String itemId);
}
