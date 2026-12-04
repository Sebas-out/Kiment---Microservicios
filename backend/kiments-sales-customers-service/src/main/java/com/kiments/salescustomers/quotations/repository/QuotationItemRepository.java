package com.kiments.salescustomers.quotations.repository;

import com.kiments.salescustomers.quotations.domain.QuotationItem;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import java.util.List;
import java.util.UUID;

@Repository
public interface QuotationItemRepository extends JpaRepository<QuotationItem, UUID> {
    List<QuotationItem> findByQuotationIdOrderByLineNumberAsc(UUID quotationId);
}
