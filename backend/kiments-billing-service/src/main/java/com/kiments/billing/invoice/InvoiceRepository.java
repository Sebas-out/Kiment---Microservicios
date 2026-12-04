package com.kiments.billing.invoice;

import com.kiments.billing.sunat.config.BoletaDispatchMode;
import com.kiments.billing.sunat.config.SunatEnvironment;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.JpaSpecificationExecutor;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.time.LocalDate;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface InvoiceRepository extends JpaRepository<Invoice, UUID>, JpaSpecificationExecutor<Invoice> {

    @EntityGraph(attributePaths = {"company", "lines", "installments"})
    Optional<Invoice> findDetailedById(UUID id);

    @org.springframework.data.jpa.repository.Lock(jakarta.persistence.LockModeType.PESSIMISTIC_WRITE)
    @Query("select i from Invoice i where i.id=:id")
    Optional<Invoice> findLockedById(@Param("id") UUID id);

    @Query("SELECT i FROM Invoice i WHERE i.saleId = :saleId AND i.status NOT IN ('REJECTED', 'VOIDED')")
    Optional<Invoice> findActiveBySaleId(@Param("saleId") UUID saleId);

    @Query("SELECT i FROM Invoice i WHERE i.company.id = :companyId AND i.environment = :env " +
           "AND i.documentType = 'BOLETA' AND i.dispatchMode = :dispatchMode " +
           "AND i.issueDate = :issueDate AND i.status = 'PENDING' AND i.summaryId IS NULL " +
           "ORDER BY i.seriesCode ASC, i.correlativeNumber ASC")
    List<Invoice> findPendingBoletasForSummary(
            @Param("companyId") UUID companyId,
            @Param("env") SunatEnvironment env,
            @Param("dispatchMode") BoletaDispatchMode dispatchMode,
            @Param("issueDate") LocalDate issueDate);

    List<Invoice> findBySummaryId(UUID summaryId);

    List<Invoice> findByVoidId(UUID voidId);
}
