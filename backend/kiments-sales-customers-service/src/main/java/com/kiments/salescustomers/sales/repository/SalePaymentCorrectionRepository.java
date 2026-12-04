package com.kiments.salescustomers.sales.repository;

import com.kiments.salescustomers.sales.domain.SalePaymentCorrection;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import java.util.List;
import java.util.UUID;

@Repository
public interface SalePaymentCorrectionRepository extends JpaRepository<SalePaymentCorrection, UUID> {
    List<SalePaymentCorrection> findBySaleIdOrderByCreatedAtDesc(UUID saleId);
}
