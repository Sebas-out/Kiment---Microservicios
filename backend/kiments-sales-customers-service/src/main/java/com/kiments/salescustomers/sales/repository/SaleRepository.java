package com.kiments.salescustomers.sales.repository;

import com.kiments.salescustomers.sales.domain.CommercialStatus;
import com.kiments.salescustomers.sales.domain.Sale;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.JpaSpecificationExecutor;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

@Repository
public interface SaleRepository extends JpaRepository<Sale, UUID>, JpaSpecificationExecutor<Sale> {

    @org.springframework.data.jpa.repository.Lock(jakarta.persistence.LockModeType.PESSIMISTIC_WRITE)
    @Query("select s from Sale s where s.id=:id")
    Optional<Sale> findLockedById(@Param("id") UUID id);

    Optional<Sale> findByOrderNumber(String orderNumber);

    @Query(value = "SELECT nextval('sales.sales_order_sequence_seq')", nativeQuery = true)
    Long nextOrderSequence();

    Optional<Sale> findByIdAndBranchId(UUID id, UUID branchId);

    @Query("select s.id from Sale s where s.commercialStatus='CONFIRMED' and s.fiscalStatus='PENDING_BILLING' and s.documentType <> 'NOTA_DE_VENTA' order by s.createdAt")
    List<UUID> pendingFiscal(org.springframework.data.domain.Pageable page);

    @org.springframework.data.jpa.repository.EntityGraph(attributePaths = {"items", "customer"})
    @Query("SELECT s FROM Sale s WHERE s.id = :id")
    Optional<Sale> findWithItemsById(@Param("id") UUID id);

    @org.springframework.data.jpa.repository.EntityGraph(attributePaths = {"items", "customer"})
    @Query("SELECT s FROM Sale s WHERE s.id = :id AND s.branchId = :branchId")
    Optional<Sale> findWithItemsByIdAndBranchId(@Param("id") UUID id, @Param("branchId") UUID branchId);

    List<Sale> findByQuotationIdOrderByCreatedAtDesc(UUID quotationId);

    default Optional<Sale> findFirstByQuotationId(UUID quotationId) {
        return findByQuotationIdOrderByCreatedAtDesc(quotationId).stream().findFirst();
    }

    boolean existsByQuotationIdAndCommercialStatusNot(UUID quotationId, CommercialStatus status);

    Page<Sale> findByCustomerIdAndCommercialStatus(UUID customerId, CommercialStatus status, Pageable pageable);

    @Query("SELECT COUNT(s) FROM Sale s WHERE s.customer.id = :customerId AND s.commercialStatus = 'CONFIRMED'")
    long countConfirmedByCustomerId(@Param("customerId") UUID customerId);

    @Query("SELECT COALESCE(SUM(s.total), 0) FROM Sale s WHERE s.customer.id = :customerId AND s.commercialStatus = 'CONFIRMED'")
    BigDecimal sumTotalSpentByCustomerId(@Param("customerId") UUID customerId);

    @Query("SELECT MAX(s.createdAt) FROM Sale s WHERE s.customer.id = :customerId AND s.commercialStatus = 'CONFIRMED'")
    Instant findLastPurchaseDateByCustomerId(@Param("customerId") UUID customerId);

    @Query("SELECT s FROM Sale s WHERE s.commercialStatus = 'CONFIRMED' AND s.createdAt >= :from AND s.createdAt <= :to " +
           "AND (:branchId IS NULL OR s.branchId = :branchId)")
    List<Sale> findConfirmedInPeriod(@Param("branchId") UUID branchId, @Param("from") Instant from, @Param("to") Instant to);
}
