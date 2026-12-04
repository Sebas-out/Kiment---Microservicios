package com.kiments.salescustomers.customers.repository;

import com.kiments.salescustomers.customers.domain.Customer;
import com.kiments.salescustomers.customers.domain.DocumentType;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.JpaSpecificationExecutor;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

@Repository
public interface CustomerRepository extends JpaRepository<Customer, UUID>, JpaSpecificationExecutor<Customer> {

    Optional<Customer> findByGenericTrueAndDeletedAtIsNull();

    Optional<Customer> findByIdAndDeletedAtIsNull(UUID id);

    Optional<Customer> findByDocumentTypeAndDocumentNumberAndDeletedAtIsNull(DocumentType type, String number);

    boolean existsByDocumentTypeAndDocumentNumberAndIdNotAndDeletedAtIsNull(DocumentType type, String number, UUID id);

    @Query("""
            SELECT c FROM Customer c
            WHERE c.deletedAt IS NULL
              AND c.documentType = :type
              AND c.documentNumber IS NOT NULL
              AND UPPER(TRIM(c.documentNumber)) = :normalizedNumber
            """)
    Optional<Customer> findActiveByNormalizedDocument(@Param("type") DocumentType type,
                                                      @Param("normalizedNumber") String normalizedNumber);

    @Query("""
            SELECT CASE WHEN COUNT(c) > 0 THEN TRUE ELSE FALSE END FROM Customer c
            WHERE c.deletedAt IS NULL
              AND c.id <> :excludeId
              AND c.documentType = :type
              AND c.documentNumber IS NOT NULL
              AND UPPER(TRIM(c.documentNumber)) = :normalizedNumber
            """)
    boolean existsActiveByNormalizedDocumentExcludingId(@Param("type") DocumentType type,
                                                         @Param("normalizedNumber") String normalizedNumber,
                                                         @Param("excludeId") UUID excludeId);

    List<Customer> findByPhoneNormalizedAndGenericFalseAndDeletedAtIsNullOrderByCreatedAtAscIdAsc(String phoneNormalized);
}
