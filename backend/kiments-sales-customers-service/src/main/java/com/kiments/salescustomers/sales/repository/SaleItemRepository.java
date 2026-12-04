package com.kiments.salescustomers.sales.repository;

import com.kiments.salescustomers.sales.domain.SaleItem;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import java.util.List;
import java.util.UUID;

@Repository
public interface SaleItemRepository extends JpaRepository<SaleItem, UUID> {
    List<SaleItem> findBySaleIdOrderByLineNumberAsc(UUID saleId);
}
