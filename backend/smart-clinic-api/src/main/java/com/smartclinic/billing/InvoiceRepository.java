package com.smartclinic.billing;

import org.springframework.data.mongodb.repository.MongoRepository;

import java.util.List;
import java.util.Optional;

public interface InvoiceRepository extends MongoRepository<Invoice, String> {
    List<Invoice> findTop50ByOrganizationIdAndStatusNotOrderByCreatedAtDesc(String organizationId, Invoice.Status status);
    Optional<Invoice> findByIdAndOrganizationId(String id, String organizationId);
}
