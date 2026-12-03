package com.smartclinic.identity.repo;

import com.smartclinic.identity.domain.PlatformUser;
import org.springframework.data.mongodb.repository.MongoRepository;

import java.util.Optional;

public interface PlatformUserRepository extends MongoRepository<PlatformUser, String> {
    Optional<PlatformUser> findByEmail(String email);
    boolean existsByEmail(String email);
}
