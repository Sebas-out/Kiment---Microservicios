package com.kiments.salescustomers.sales.repository;

import com.kiments.salescustomers.sales.domain.SalePayment;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

@Repository
public interface SalePaymentRepository extends JpaRepository<SalePayment, UUID> {
    List<SalePayment> findBySaleIdOrderByCreatedAtAsc(UUID saleId);
    Optional<SalePayment> findByIdAndSaleId(UUID id, UUID saleId);
}
