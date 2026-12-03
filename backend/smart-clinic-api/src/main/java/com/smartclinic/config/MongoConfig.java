package com.smartclinic.config;

import com.smartclinic.identity.service.AuthUser;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.data.domain.AuditorAware;
import org.springframework.data.mongodb.MongoDatabaseFactory;
import org.springframework.data.mongodb.MongoTransactionManager;
import org.springframework.data.mongodb.config.EnableMongoAuditing;
import org.springframework.security.core.context.SecurityContextHolder;

import java.util.Optional;

/** Transactions require a replica set; docker-compose starts MongoDB as rs0. */
@Configuration
@EnableMongoAuditing
public class MongoConfig {

    @Bean
    MongoTransactionManager transactionManager(MongoDatabaseFactory factory) {
        return new MongoTransactionManager(factory);
    }

    @Bean
    org.springframework.transaction.support.TransactionTemplate transactionTemplate(MongoTransactionManager tm) {
        return new org.springframework.transaction.support.TransactionTemplate(tm);
    }

    @Bean
    AuditorAware<String> auditorAware() {
        return () -> {
            var auth = SecurityContextHolder.getContext().getAuthentication();
            if (auth != null && auth.getPrincipal() instanceof AuthUser u) return Optional.of(u.userId());
            return Optional.of("SYSTEM");
        };
    }
}
