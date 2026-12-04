package com.kiments.cataloginventory.inventory.repository;

import com.kiments.cataloginventory.inventory.domain.StockOperation;
import com.kiments.cataloginventory.inventory.domain.StockOperationType;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

@Repository
public interface StockOperationRepository extends JpaRepository<StockOperation, UUID> {

    Optional<StockOperation> findByReferenceTypeAndReferenceIdAndType(
            String referenceType, String referenceId, StockOperationType type);

    List<StockOperation> findByReferenceTypeAndReferenceIdOrderByOccurredAtDesc(
            String referenceType, String referenceId);
}
