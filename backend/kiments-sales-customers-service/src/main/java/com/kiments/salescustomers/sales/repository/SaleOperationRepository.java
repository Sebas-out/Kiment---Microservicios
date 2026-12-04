package com.kiments.salescustomers.sales.repository;

import com.kiments.salescustomers.sales.domain.SaleOperation;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import java.util.List;
import java.util.UUID;

@Repository
public interface SaleOperationRepository extends JpaRepository<SaleOperation, UUID> {
    List<SaleOperation> findBySaleIdOrderByCreatedAtAsc(UUID saleId);
}
