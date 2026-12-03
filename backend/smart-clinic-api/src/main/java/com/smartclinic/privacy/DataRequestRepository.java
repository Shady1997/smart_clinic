package com.smartclinic.privacy;

import org.springframework.data.mongodb.repository.MongoRepository;

import java.util.List;
import java.util.Optional;

public interface DataRequestRepository extends MongoRepository<DataRequest, String> {
    Optional<DataRequest> findFirstByUserIdAndStatus(String userId, DataRequest.Status status);
    List<DataRequest> findTop20ByUserIdOrderByCreatedAtDesc(String userId);
    List<DataRequest> findTop100ByStatusOrderByCreatedAtAsc(DataRequest.Status status);
}
