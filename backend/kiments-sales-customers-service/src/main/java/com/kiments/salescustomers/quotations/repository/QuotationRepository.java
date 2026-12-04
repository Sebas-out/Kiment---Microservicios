package com.kiments.salescustomers.quotations.repository;

import com.kiments.salescustomers.quotations.domain.Quotation;
import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.JpaSpecificationExecutor;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import java.util.Optional;
import java.util.UUID;

@Repository
public interface QuotationRepository extends JpaRepository<Quotation, UUID>, JpaSpecificationExecutor<Quotation> {
    Optional<Quotation> findByQuotationNumber(String quotationNumber);

    @EntityGraph(attributePaths = {"items", "customer"})
    @Query("SELECT q FROM Quotation q WHERE q.id = :id")
    Optional<Quotation> findWithItemsById(@Param("id") UUID id);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("SELECT q FROM Quotation q WHERE q.id = :id")
    Optional<Quotation> findByIdForUpdate(@Param("id") UUID id);
}
