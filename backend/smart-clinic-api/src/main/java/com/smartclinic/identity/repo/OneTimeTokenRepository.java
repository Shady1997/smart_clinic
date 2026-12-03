package com.smartclinic.identity.repo;

import com.smartclinic.identity.domain.OneTimeToken;
import org.springframework.data.mongodb.repository.MongoRepository;

import java.util.Optional;

public interface OneTimeTokenRepository extends MongoRepository<OneTimeToken, String> {
    Optional<OneTimeToken> findByTokenHash(String tokenHash);
}
