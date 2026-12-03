package com.smartclinic.medications;

import org.springframework.data.mongodb.repository.MongoRepository;

import java.util.Collection;
import java.util.List;
import java.util.Optional;

public interface DrugInteractionRepository extends MongoRepository<DrugInteraction, String> {
    List<DrugInteraction> findByAInAndBIn(Collection<String> a, Collection<String> b);
    Optional<DrugInteraction> findByAAndB(String a, String b);
}
