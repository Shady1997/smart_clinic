package com.smartclinic.payments;

import com.smartclinic.payments.domain.PaymentPurpose;
import com.smartclinic.payments.domain.PaymentStatus;
import com.smartclinic.payments.domain.PaymentTransaction;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.mongodb.repository.MongoRepository;

import java.time.Instant;
import java.util.Collection;
import java.util.List;
import java.util.Optional;

public interface PaymentTransactionRepository extends MongoRepository<PaymentTransaction, String> {
    Optional<PaymentTransaction> findByProviderAndProviderReference(String provider, String providerReference);
    Optional<PaymentTransaction> findByIdempotencyKey(String key);
    Optional<PaymentTransaction> findByIdAndClinicId(String id, String clinicId);
    Optional<PaymentTransaction> findByIdAndPayerUserId(String id, String payerUserId);
    Page<PaymentTransaction> findByClinicIdOrderByCreatedAtDesc(String clinicId, Pageable page);
    List<PaymentTransaction> findByPayerUserIdOrderByCreatedAtDesc(String payerUserId);
    List<PaymentTransaction> findByPurposeAndReferenceIdOrderByCreatedAtDesc(PaymentPurpose purpose, String referenceId);
    List<PaymentTransaction> findTop50ByStatusInAndCreatedAtBefore(Collection<PaymentStatus> statuses, Instant before);
}
